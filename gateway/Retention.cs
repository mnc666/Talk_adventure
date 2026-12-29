using Microsoft.EntityFrameworkCore;

namespace EnglishWei;

public sealed class Retention(IServiceScopeFactory scopeFactory, ILogger<Retention> logger) : BackgroundService
{
    protected override async Task ExecuteAsync(CancellationToken stoppingToken)
    {
        using var timer = new PeriodicTimer(TimeSpan.FromMinutes(5));
        do {
            try {
                using var scope = scopeFactory.CreateScope();
                var db = scope.ServiceProvider.GetRequiredService<BetaDb>();
                var now = DateTimeOffset.UtcNow;
                await db.Jobs.Where(j => j.ProtectedResult != null && j.Updated < now.AddDays(-1))
                    .ExecuteUpdateAsync(u => u.SetProperty(j => j.ProtectedResult, (string?)null), stoppingToken);
                // Reclaim never-dispatched reservations. An interrupted provider call is never re-uploaded.
                var ids = await db.Jobs.AsNoTracking().Where(j => (j.State == "RESERVED" || j.State == "RUNNING")
                    && j.Updated < now.AddMinutes(-5) || (j.State == "POLL" || j.State == "UNKNOWN") && j.Updated < now.AddDays(-1))
                    .Select(x => new { x.Id, x.TesterId, x.Updated }).Take(100).ToListAsync(stoppingToken);
                foreach (var id in ids)
                    await db.Write(async () => {
                        await db.Lock(id.TesterId);
                        var j = await db.Jobs.FindAsync(id.Id);
                        if (j == null || j.Updated != id.Updated) return false;
                        if (j.State == "RUNNING")
                        {
                            j.State = j.ProtectedOrder == null ? "UNKNOWN" : "POLL";
                            j.Issue = "NEEDS_RECONCILIATION";
                        }
                        else
                        {
                            j.State = j.State == "RESERVED" ? "RETRY" : "FAILED";
                            j.Issue = "JOB_EXPIRED";
                            j.ProtectedOrder = null;
                            await Accounting.Settle(db, j, false, now);
                        }
                        j.Updated = now;
                        return true;
                    });
            } catch (Exception e) when (!stoppingToken.IsCancellationRequested) {
                logger.LogWarning("Job maintenance {Category}", e.GetType().Name);
            }
        } while (await timer.WaitForNextTickAsync(stoppingToken));
    }
}
