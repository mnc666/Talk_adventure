using System.Security.Cryptography;
using System.Text;
using Microsoft.AspNetCore.DataProtection;
using Microsoft.EntityFrameworkCore;

namespace EnglishWei;

public record Activation(string Code, Guid InstallationId, string InstallSecret);
public record Refresh(Guid BindingId, Guid InstallationId, string InstallSecret);
public record UserSession(Guid TesterId, Guid BindingId, int Version);
public record Plan(int Vision, int Speech, int Caption)
{
    public IEnumerable<(string Name, int Limit)> Values =>
        [("VISION", Vision), ("SPEECH", Speech), ("CAPTION", Caption)];
}

public sealed class Accounts(BetaDb db, IDataProtectionProvider keys, TimeProvider clock, IConfiguration config)
{
    readonly ITimeLimitedDataProtector tokens = keys.CreateProtector("englishwei.mobile.v1").ToTimeLimitedDataProtector();
    public DateTimeOffset Now => clock.GetUtcNow();
    public string Zone => config["QuotaZone"] ?? "Asia/Shanghai";
    public (DateOnly Day, DateTimeOffset ResetAt) Period(string zone)
    {
        var tz = TimeZoneInfo.FindSystemTimeZoneById(zone);
        var day = DateOnly.FromDateTime(TimeZoneInfo.ConvertTime(Now, tz).DateTime);
        return (day, TimeZoneInfo.ConvertTimeToUtc(day.AddDays(1).ToDateTime(TimeOnly.MinValue), tz));
    }

    public static string Digest(string text) => Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(text)));
    static string Proof(string? secret)
    {
        if (secret == null || secret.Length is < 40 or > 128) throw new Problem(400, "INVALID_INSTALLATION");
        return Digest(secret);
    }

    public async Task<Tester> RequireActive(UserSession s, bool locked = false)
    {
        var person = locked ? await db.Lock(s.TesterId) :
            await db.Testers.AsNoTracking().SingleOrDefaultAsync(t => t.Id == s.TesterId);
        if (person == null || !person.Enabled || person.Version != s.Version ||
            !await db.Bindings.AnyAsync(d => d.Id == s.BindingId && d.TesterId == s.TesterId &&
                d.Version == s.Version && d.RevokedAt == null))
            throw new Problem(401, "BINDING_REVOKED");
        return person;
    }

    public async Task<UserSession> Authenticate(HttpContext http)
    {
        var header = http.Request.Headers.Authorization.ToString();
        if (!header.StartsWith("Bearer ", StringComparison.Ordinal) || header.Length > 2048)
            throw new Problem(401, "SESSION_REQUIRED");
        UserSession session;
        try {
            var parts = tokens.Unprotect(header[7..]).Split('/');
            session = new(Guid.Parse(parts[0]), Guid.Parse(parts[1]), int.Parse(parts[2]));
        } catch (CryptographicException) { throw new Problem(401, "SESSION_EXPIRED"); }
        await RequireActive(session);
        return session;
    }

    SessionData IssueToken(DeviceBinding d) => new(d.TesterId, d.Id, d.Version,
        tokens.Protect($"{d.TesterId}/{d.Id}/{d.Version}", TimeSpan.FromHours(12)));

    public async Task<SessionData> RefreshSession(Refresh r)
    {
        var hash = Proof(r.InstallSecret);
        var d = await db.Bindings.AsNoTracking().SingleOrDefaultAsync(x => x.Id == r.BindingId &&
            x.InstallationId == r.InstallationId && x.ProofDigest == hash && x.RevokedAt == null)
            ?? throw new Problem(401, "BINDING_REVOKED");
        await RequireActive(new(d.TesterId, d.Id, d.Version));
        return IssueToken(d);
    }

    public Task<SessionData> Activate(Activation a) => db.Write(async () => {
        if (a.InstallationId == Guid.Empty || string.IsNullOrWhiteSpace(a.Code) || a.Code.Length > 80)
            throw new Problem(400, "INVALID_INVITE");
        var digest = Digest(a.Code.Trim().Replace("-", "").ToUpperInvariant());
        var proof = Proof(a.InstallSecret);
        var lookup = await db.Invites.AsNoTracking().SingleOrDefaultAsync(i => i.Digest == digest)
            ?? throw new Problem(400, "INVALID_INVITE");
        var t = await db.Lock(lookup.TesterId);
        var invite = await db.Invites.SingleAsync(i => i.Digest == digest);
        if (!t.Enabled) throw new Problem(403, "TESTER_DISABLED");
        if (invite.BindingId is Guid bound)
        {
            var d = await db.Bindings.SingleAsync(x => x.Id == bound);
            if (d.RevokedAt != null || d.Version != t.Version) throw new Problem(401, "BINDING_REVOKED");
            if (d.InstallationId != a.InstallationId || d.ProofDigest != proof)
                throw new Problem(409, "INVITE_BOUND");
            return IssueToken(d);
        }
        if (invite.Expires <= Now) throw new Problem(400, "INVITE_EXPIRED");
        if (await db.Bindings.AnyAsync(x => x.TesterId == t.Id && x.RevokedAt == null))
            throw new Problem(409, "INVITE_BOUND");
        var next = new DeviceBinding { TesterId = t.Id, Version = t.Version,
            InstallationId = a.InstallationId, ProofDigest = proof };
        db.Bindings.Add(next);
        invite.Consumed = Now;
        invite.BindingId = next.Id;
        return IssueToken(next);
    });

    public async Task<AccountData> Me(UserSession session)
    {
        var limits = await db.Policies.AsNoTracking().Where(x => x.TesterId == session.TesterId).ToListAsync();
        var quotas = new List<QuotaData>();
        foreach (var p in limits)
        {
            var (day, resetAt) = Period(p.Zone);
            var d = await db.Days.FindAsync(session.TesterId, day, p.Feature);
            quotas.Add(new(p.Feature, p.Limit, d?.Used ?? 0, d?.Reserved ?? 0, resetAt));
        }
        return new(session.TesterId, session.BindingId, session.Version, quotas);
    }

    void Audit(string actor, Guid id, string action) =>
        db.Audit.Add(new() { TesterId = id, Actor = actor, At = Now, Action = action });

    string IssueCode(Tester t)
    {
        var code = Convert.ToHexString(RandomNumberGenerator.GetBytes(12));
        db.Invites.Add(new Invite { Digest = Digest(code), TesterId = t.Id,
            Mask = "•••• " + code[^4..], Expires = Now.AddDays(7) });
        return string.Join("-", code.Chunk(6).Select(c => new string(c)));
    }

    public Task<List<string>> Create(string actor, string label, int count, Plan plan) => db.Write(async () => {
        if (string.IsNullOrWhiteSpace(label) || label.Length > 50 || count is < 1 or > 50)
            throw new Problem(400, "INVALID_LABEL");
        var codes = new List<string>();
        for (int i = 1; i <= count; i++)
        {
            var t = new Tester { Label = count == 1 ? label.Trim() : $"{label.Trim()}-{i:D2}" };
            db.Testers.Add(t);
            await UpdatePlan(t.Id, plan);
            Audit(actor, t.Id, "ISSUE");
            codes.Add(t.Label + "   " + IssueCode(t));
        }
        return codes;
    });

    async Task UpdatePlan(Guid id, Plan plan)
    {
        foreach (var (feature, limit) in plan.Values)
        {
            if (limit is < 0 or > 10000) throw new Problem(400, "BAD_LIMIT");
            var p = await db.Policies.FindAsync(id, feature);
            if (p == null)
            {
                p = new() { TesterId = id, Feature = feature, Zone = Zone };
                db.Policies.Add(p);
            }
            p.Limit = limit;
            p.EffectiveDate = Period(p.Zone).Day;
        }
    }

    public Task<bool> SetLimits(string actor, Guid id, Plan plan) => db.Write(async () => {
        await db.Lock(id);
        await UpdatePlan(id, plan);
        Audit(actor, id, $"LIMIT {plan.Vision}/{plan.Speech}/{plan.Caption}");
        return true;
    });

    public Task<string?> Reset(string actor, Guid id, bool disable, int version) => db.Write(async () => {
        var t = await db.Lock(id);
        if (t.Version != version) throw new Problem(409, "STALE_BINDING_VERSION");
        t.Version++;
        t.Enabled = !disable;
        await db.Bindings.Where(x => x.TesterId == id && x.RevokedAt == null)
            .ExecuteUpdateAsync(u => u.SetProperty(x => x.RevokedAt, Now));
        await db.Invites.Where(x => x.TesterId == id && x.Consumed == null)
            .ExecuteUpdateAsync(u => u.SetProperty(x => x.Expires, Now));
        foreach (var j in await db.Jobs.Where(j => j.TesterId == id && j.State == "RESERVED").ToListAsync())
            await Accounting.Cancel(db, j, Now);
        await db.Grants.Where(g => db.Bindings.Any(b => b.Id == g.BindingId && b.TesterId == id))
            .ExecuteUpdateAsync(u => u.SetProperty(g => g.Allowed, false));
        Audit(actor, id, disable ? "DISABLE" : "RESET");
        return disable ? null : IssueCode(t);
    });
}
