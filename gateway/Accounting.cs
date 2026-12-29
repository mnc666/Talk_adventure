using Microsoft.EntityFrameworkCore;

namespace EnglishWei;

public static class Accounting
{
    public static async Task Reserve(BetaDb db, Accounts accounts, ServiceJob job, string feature)
    {
        var policy = await db.Policies.FindAsync(job.TesterId, feature) ?? throw new Problem(403, "NO_POLICY");
        var (day, resetAt) = accounts.Period(policy.Zone);
        var usage = await db.Days.FindAsync(job.TesterId, day, feature);
        if (usage == null)
        {
            usage = new() { TesterId = job.TesterId, Day = day, Feature = feature };
            db.Days.Add(usage);
        }
        if (usage.Used + usage.Reserved >= policy.Limit)
            throw new Problem(429, "DAILY_QUOTA_EXCEEDED", resetAt);
        usage.Reserved++;
        var row = await db.Ledger.FindAsync(job.Id);
        if (row == null)
            db.Ledger.Add(new() { JobId = job.Id, TesterId = job.TesterId, Day = day, Feature = feature });
        else
        {
            if (row.State != "RELEASED") throw new Problem(409, "ALREADY_RESERVED");
            row.Day = day;
            row.State = "RESERVED";
            row.Settled = null;
        }
    }

    // Always charge the date of reservation, even if the provider finished after midnight.
    public static async Task Settle(BetaDb db, ServiceJob job, bool charge, DateTimeOffset now)
    {
        var row = await db.Ledger.FindAsync(job.Id);
        if (row is not { State: "RESERVED" }) return;
        var usage = await db.Days.FindAsync(row.TesterId, row.Day, row.Feature)
            ?? throw new InvalidOperationException("Missing quota reservation");
        usage.Reserved--;
        if (charge) usage.Used++;
        row.State = charge ? "USED" : "RELEASED";
        row.Settled = now;
    }

    public static async Task Cancel(BetaDb db, ServiceJob job, DateTimeOffset now)
    {
        job.State = "CANCELLED";
        job.ProtectedResult = job.ProtectedOrder = null;
        job.Updated = now;
        await Settle(db, job, false, now);
    }
}
