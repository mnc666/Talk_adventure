using Microsoft.AspNetCore.Identity.EntityFrameworkCore;
using Microsoft.EntityFrameworkCore;

namespace EnglishWei;

public sealed class BetaDb(DbContextOptions<BetaDb> options) : IdentityDbContext(options)
{
    public DbSet<Tester> Testers => Set<Tester>();
    public DbSet<Invite> Invites => Set<Invite>();
    public DbSet<DeviceBinding> Bindings => Set<DeviceBinding>();
    public DbSet<QuotaPolicy> Policies => Set<QuotaPolicy>();
    public DbSet<DailyUsage> Days => Set<DailyUsage>();
    public DbSet<ServiceJob> Jobs => Set<ServiceJob>();
    public DbSet<UsageEntry> Ledger => Set<UsageEntry>();
    public DbSet<AdminAudit> Audit => Set<AdminAudit>();
    public DbSet<VideoGrant> Grants => Set<VideoGrant>();

    protected override void OnModelCreating(ModelBuilder b)
    {
        base.OnModelCreating(b);
        b.Entity<Tester>().HasIndex(t => t.Label).IsUnique();
        b.Entity<Invite>().HasKey(i => i.Digest);
        b.Entity<Invite>().HasIndex(i => i.TesterId);
        b.Entity<DeviceBinding>().HasIndex(x => x.TesterId).IsUnique().HasFilter("\"RevokedAt\" IS NULL");
        b.Entity<QuotaPolicy>().HasKey(x => new { x.TesterId, x.Feature });
        b.Entity<DailyUsage>().HasKey(x => new { x.TesterId, x.Day, x.Feature });
        b.Entity<DailyUsage>().ToTable(t => t.HasCheckConstraint("non_negative", "\"Used\" >= 0 AND \"Reserved\" >= 0"));
        b.Entity<ServiceJob>().HasIndex(x => new { x.TesterId, x.Kind, x.RequestId }).IsUnique();
        b.Entity<ServiceJob>().HasIndex(x => new { x.BindingId, x.VideoId });
        b.Entity<ServiceJob>().HasIndex(x => x.Updated);
        b.Entity<UsageEntry>().HasKey(x => x.JobId);
        b.Entity<VideoGrant>().HasKey(x => new { x.BindingId, x.VideoId });
        b.Entity<AdminAudit>().HasIndex(x => x.At);
        b.Entity<DeviceBinding>().HasOne<Tester>().WithMany().HasForeignKey(x => x.TesterId);
        b.Entity<Invite>().HasOne<Tester>().WithMany().HasForeignKey(x => x.TesterId);
        b.Entity<QuotaPolicy>().HasOne<Tester>().WithMany().HasForeignKey(x => x.TesterId);
        b.Entity<DailyUsage>().HasOne<Tester>().WithMany().HasForeignKey(x => x.TesterId);
        b.Entity<ServiceJob>().HasOne<DeviceBinding>().WithMany().HasForeignKey(x => x.BindingId);
        b.Entity<UsageEntry>().HasOne<ServiceJob>().WithOne().HasForeignKey<UsageEntry>(x => x.JobId);
        b.Entity<VideoGrant>().HasOne<DeviceBinding>().WithMany().HasForeignKey(x => x.BindingId);
    }

    // Every short state transition for one person takes this same row lock. No provider I/O here.
    public async Task<Tester> Lock(Guid id) =>
        await Testers.FromSql($"SELECT * FROM \"Testers\" WHERE \"Id\"={id} FOR UPDATE")
            .SingleOrDefaultAsync() ?? throw new Problem(401, "BINDING_REVOKED");

    public async Task<T> Write<T>(Func<Task<T>> action)
    {
        ChangeTracker.Clear();
        await using var tx = await Database.BeginTransactionAsync();
        var value = await action();
        await SaveChangesAsync();
        await tx.CommitAsync();
        return value;
    }
}

public sealed class Tester
{
    public Guid Id { get; set; } = Guid.NewGuid();
    public string Label { get; set; } = "";
    public bool Enabled { get; set; } = true;
    public int Version { get; set; } = 1;
}

public sealed class Invite
{
    public string Digest { get; set; } = "";
    public string Mask { get; set; } = "";
    public Guid TesterId { get; set; }
    public DateTimeOffset Expires { get; set; }
    public DateTimeOffset? Consumed { get; set; }
    public Guid? BindingId { get; set; }
}

public sealed class DeviceBinding
{
    public Guid Id { get; set; } = Guid.NewGuid();
    public Guid TesterId { get; set; }
    public Guid InstallationId { get; set; }
    public string ProofDigest { get; set; } = "";
    public int Version { get; set; }
    public DateTimeOffset? RevokedAt { get; set; }
}

public sealed class QuotaPolicy
{
    public Guid TesterId { get; set; }
    public string Feature { get; set; } = "";
    public int Limit { get; set; }
    public DateOnly EffectiveDate { get; set; }
    public string Zone { get; set; } = "Asia/Shanghai";
}

public sealed class DailyUsage
{
    public Guid TesterId { get; set; }
    public DateOnly Day { get; set; }
    public string Feature { get; set; } = "";
    public int Used { get; set; }
    public int Reserved { get; set; }
}

public sealed class ServiceJob
{
    public Guid Id { get; set; } = Guid.NewGuid();
    public Guid TesterId { get; set; }
    public Guid BindingId { get; set; }
    public string Kind { get; set; } = "";
    public Guid RequestId { get; set; }
    public string Digest { get; set; } = "";
    public Guid? VideoId { get; set; }
    public long ConsentVersion { get; set; }
    public long Revision { get; set; }
    public int? Line { get; set; }
    public Guid? ParentId { get; set; }
    public string State { get; set; } = "RESERVED";
    public string? Issue { get; set; }
    public string? ProtectedOrder { get; set; }
    public string? ProtectedResult { get; set; }
    public DateTimeOffset? RetryAt { get; set; }
    public DateTimeOffset Updated { get; set; }
}

public sealed class UsageEntry
{
    public Guid JobId { get; set; }
    public Guid TesterId { get; set; }
    public string Feature { get; set; } = "";
    public DateOnly Day { get; set; }
    public string State { get; set; } = "RESERVED";
    public DateTimeOffset? Settled { get; set; }
}

public sealed class VideoGrant
{
    public Guid VideoId { get; set; }
    public Guid BindingId { get; set; }
    public long Version { get; set; }
    public bool Allowed { get; set; }
    public Guid? ParentId { get; set; }
}

public sealed class AdminAudit
{
    public long Id { get; set; }
    public Guid TesterId { get; set; }
    public string Actor { get; set; } = "";
    public string Action { get; set; } = "";
    public DateTimeOffset At { get; set; }
}

public sealed class Problem(int status, string code, DateTimeOffset? resetAt = null) : Exception(code)
{
    public int Status => status;
    public string Code => Message;
    public DateTimeOffset? ResetAt => resetAt;
}
