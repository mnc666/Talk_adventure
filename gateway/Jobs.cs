using System.Text.Json.Nodes;
using Microsoft.AspNetCore.DataProtection;
using Microsoft.EntityFrameworkCore;

namespace EnglishWei;

public record ProviderReply(int Status, JsonObject Data);
public sealed class Adapter(HttpClient client)
{
    public const string AssessmentNotConfigured = "ASSESS_NOT_CONFIGURED";

    public async Task<ProviderReply> Send(string kind, JsonObject payload)
    {
        using var r = await client.PostAsJsonAsync("internal/" + kind, payload);
        if (kind == "ASSESS" && (int)r.StatusCode == 503)
        {
            // Only this explicit pre-dispatch refusal may be exposed to the mobile client.
            // A malformed error body must not turn a definite 503 into an unknown order.
            try
            {
                var data = JsonNode.Parse(await r.Content.ReadAsByteArrayAsync());
                if (data is JsonObject obj && obj["error"] is JsonValue value &&
                    value.TryGetValue<string>(out var code) && code == AssessmentNotConfigured)
                    return new(503, new() { ["error"] = AssessmentNotConfigured });
            }
            catch (System.Text.Json.JsonException) { }
        }
        if ((int)r.StatusCode == 503 || (int)r.StatusCode == 429)
            return new(503, new() { ["error"] = "SERVICE_UNAVAILABLE" });
        var result = await r.Content.ReadFromJsonAsync<JsonObject>() ?? throw new IOException();
        return new((int)r.StatusCode, result);
    }
}

public sealed class Jobs(BetaDb db, Accounts accounts, Adapter adapter, IDataProtectionProvider keys, IConfiguration settings)
{
    readonly IDataProtector results = keys.CreateProtector("englishwei.results.v1");
    readonly IDataProtector orders = keys.CreateProtector("englishwei.orders.v1");
    DateTimeOffset Now => accounts.Now;

    IResult Reply(ServiceJob j)
    {
        if (j.State == "CANCELLED") throw new Problem(410, "CANCELLED");
        if (j.State is "FAILED" or "RETRY")
            throw new Problem(j.State == "RETRY" ? 503 : 422, j.Issue ?? "INPUT_REJECTED", j.RetryAt);
        if (j.State is "READY" or "INVALID")
        {
            if (j.ProtectedResult == null || j.Updated < Now.AddDays(-1)) throw new Problem(410, "RESULT_EXPIRED");
            var value = JsonNode.Parse(results.Unprotect(j.ProtectedResult))!.AsObject();
            value["jobId"] = j.Id;
            return Results.Json(value);
        }
        return Results.Json(new Waiting(j.Id, j.State == "UNKNOWN" ? "UNKNOWN" : "PROCESSING",
            j.RetryAt ?? Now.AddSeconds(12)), statusCode: 202);
    }

    async Task<ServiceJob> Owned(UserSession s, Guid id) =>
        await db.Jobs.SingleOrDefaultAsync(j => j.Id == id && j.TesterId == s.TesterId && j.BindingId == s.BindingId)
        ?? throw new Problem(404, "JOB_NOT_FOUND");

    async Task<bool> Granted(ServiceJob j)
    {
        if (j.VideoId == null) return true;
        var g = await db.Grants.FindAsync(j.BindingId, j.VideoId);
        return g is { Allowed: true } && g.Version == j.ConsentVersion;
    }

    async Task CheckVideo(ServiceJob j)
    {
        if (j.VideoId is not Guid video) return;
        var g = await db.Grants.FindAsync(j.BindingId, video);
        if (g == null)
        {
            if (j.Kind != "ASR") throw new Problem(403, "CONSENT_REQUIRED");
            g = new() { BindingId = j.BindingId, VideoId = video };
            db.Grants.Add(g);
        }
        if (g.Version > j.ConsentVersion || g.Version == j.ConsentVersion && !g.Allowed)
            throw new Problem(409, "CONSENT_REVOKED");
        if (j.Kind == "ASR")
        {
            if (g.ParentId is Guid prior && prior != j.Id &&
                await db.Jobs.AnyAsync(x => x.Id == prior && x.State != "CANCELLED" && x.State != "FAILED"))
                throw new Problem(409, "DUPLICATE_VIDEO");
            g.ParentId = j.Id;
        }
        else
        {
            if (g.ParentId == null || !await db.Jobs.AnyAsync(x => x.Id == g.ParentId && x.State == "READY"))
                throw new Problem(403, "CONSENT_REQUIRED");
            j.ParentId = g.ParentId;
            if (await db.Jobs.AnyAsync(x => x.ParentId == g.ParentId && x.Line == j.Line &&
                x.Revision >= j.Revision && x.Id != j.Id && x.State != "CANCELLED" && x.ConsentVersion == j.ConsentVersion))
                throw new Problem(409, "STALE_REVISION");
            if (j.Revision > 1 && await db.Jobs.CountAsync(x => x.ParentId == g.ParentId &&
                x.Line == j.Line && x.Revision > 1 && x.Id != j.Id) >= settings.GetValue("RevisionLimit", 10))
                throw new Problem(409, "REVISION_LIMIT");
            // A slow translation from an earlier edit must not be returned after this edit.
            var outdated = await db.Jobs.Where(x => x.ParentId == g.ParentId && x.Line == j.Line &&
                x.Revision < j.Revision && x.State != "CANCELLED").ToListAsync();
            foreach (var old in outdated) await Accounting.Cancel(db, old, Now);
        }
        // Each ASR or translated line carries the explicit, monotonic consent version.
        g.Version = j.ConsentVersion;
        g.Allowed = true;
    }

    public async Task<IResult> Start(UserSession session, Input input)
    {
        var digest = input.Fingerprint();
        var job = await db.Write(async () => {
            await accounts.RequireActive(session, true);
            var item = await db.Jobs.SingleOrDefaultAsync(x => x.TesterId == session.TesterId &&
                x.Kind == input.Kind && x.RequestId == input.RequestId);
            if (item != null)
            {
                if (item.BindingId != session.BindingId || item.Digest != digest)
                    throw new Problem(409, "IDEMPOTENCY_CONFLICT");
                if (!await Granted(item)) throw new Problem(410, "CONSENT_REVOKED");
                if (item.State != "RETRY" || item.RetryAt > Now) return item;
            }
            else
            {
                item = new ServiceJob { TesterId = session.TesterId, BindingId = session.BindingId,
                    RequestId = input.RequestId, Digest = digest, Kind = input.Kind, VideoId = input.VideoId,
                    ConsentVersion = input.ConsentVersion, Revision = input.Revision, Line = input.Line };
                db.Jobs.Add(item);
            }
            await CheckVideo(item);
            if (input.Feature is string capability) await Accounting.Reserve(db, accounts, item, capability);
            item.State = "RESERVED";
            item.Updated = Now;
            item.RetryAt = null;
            item.Issue = null;
            return item;
        });
        return job.State == "RESERVED" ? await Dispatch(session, job.Id, input.Payload) : Reply(job);
    }

    public async Task<IResult> Find(UserSession s, string kind, Guid requestId)
    {
        var j = await db.Jobs.AsNoTracking().SingleOrDefaultAsync(x => x.Kind == kind &&
            x.TesterId == s.TesterId && x.BindingId == s.BindingId && x.RequestId == requestId);
        if (j == null || j.State == "RETRY" && j.RetryAt <= Now)
            throw new Problem(404, "JOB_NOT_FOUND");
        return await Get(s, j.Id);
    }

    public Task<IResult> Get(UserSession session, Guid id) => Dispatch(session, id, null);

    async Task<IResult> Dispatch(UserSession s, Guid id, JsonObject? payload)
    {
        var poll = payload == null;
        var (job, send) = await db.Write(async () => {
            await accounts.RequireActive(s, true);
            var j = await Owned(s, id);
            if (!await Granted(j)) throw new Problem(410, "CONSENT_REVOKED");
            // A second submit can observe RESERVED, but only this state transition wins.
            if (poll ? j.State != "POLL" || j.RetryAt > Now : j.State != "RESERVED") return (j, false);
            if (poll)
                payload = JsonNode.Parse(orders.Unprotect(j.ProtectedOrder!))!.AsObject();
            j.State = "RUNNING";
            j.Updated = Now;
            return (j, true);
        });
        if (!send) return Reply(job);

        ProviderReply? reply;
        try
        {
            reply = await adapter.Send(job.Kind, payload!);
            if (reply.Status == 200) Validate(job.Kind, reply.Data);
        }
        catch (Exception e) when (e is IOException or TaskCanceledException or HttpRequestException
                                  or InvalidOperationException or System.Text.Json.JsonException or FormatException)
        {
            // A transport failure does not prove that an upload was never received.
            reply = null;
        }

        var done = await db.Write(async () => {
            var t = await db.Lock(s.TesterId);
            var j = await Owned(s, id);
            if (j.State != "RUNNING") return j;
            j.Updated = Now;
            if (t.Version != s.Version || !t.Enabled || !await Granted(j))
            {
                await Accounting.Cancel(db, j, Now);
                return j;
            }
            if (reply == null || reply.Status is 502 or 504 or 500)
            {
                j.State = j.ProtectedOrder != null ? "POLL" : "UNKNOWN";
                j.Issue = "NEEDS_RECONCILIATION";
                j.RetryAt = Now.AddSeconds(60);
            }
            else if (reply.Status != 200)
            {
                j.Issue = reply.Status switch {
                    400 or 415 => j.Kind == "VISION" ? "BAD_IMAGE" : "BAD_INPUT",
                    422 => j.Kind == "VISION" ? "UNCLEAR" : "INVALID_AUDIO",
                    503 when (string?)reply.Data["error"] == Adapter.AssessmentNotConfigured => Adapter.AssessmentNotConfigured,
                    _ => "SERVICE_UNAVAILABLE" };
                var retry = reply.Status is 401 or 403 or 429 or 503;
                j.State = retry ? (poll ? "POLL" : "RETRY") : "FAILED";
                j.RetryAt = retry ? Now.AddSeconds(60) : null;
                if (j.State != "POLL") await Accounting.Settle(db, j, false, Now);
            }
            else if (j.Kind == "ASR" && (string?)reply.Data["status"] == "PROCESSING")
            {
                j.ProtectedOrder = orders.Protect(new JsonObject {
                    ["orderId"] = (string?)reply.Data["orderId"], ["nonce"] = (string?)reply.Data["nonce"]
                }.ToJsonString());
                j.State = "POLL";
                j.RetryAt = Now.AddSeconds(10);
            }
            else
            {
                var data = reply.Data;
                data.Remove("orderId");
                data.Remove("nonce");
                j.State = (string?)data["status"] == "INVALID" ? "INVALID" : "READY";
                j.Issue = j.State == "INVALID" ? "INVALID_AUDIO" : null;
                j.RetryAt = null;
                j.ProtectedOrder = null;
                j.ProtectedResult = results.Protect(data.ToJsonString());
                await Accounting.Settle(db, j, j.State == "READY", Now);
            }
            return j;
        });
        return Reply(done);
    }

    static void Validate(string kind, JsonObject data)
    {
        var status = (string?)data["status"];
        var valid = kind switch {
            "VISION" => data["words"] is JsonArray { Count: > 0 } && data["english"] != null && data["chinese"] != null,
            "ASR" when status == "PROCESSING" => data["orderId"] != null && data["nonce"] != null,
            "ASR" => status == "READY" && data["cues"] is JsonArray { Count: > 0 },
            "ASSESS" => status == "INVALID" || status == "READY" && (int?)data["score"] is >= 0 and <= 100,
            _ => !string.IsNullOrWhiteSpace((string?)data["chinese"])
        };
        if (!valid) throw new IOException();
    }

    public Task<IResult> Cancel(UserSession s, Guid id, Guid? videoId, long? consentVersion) => db.Write<IResult>(async () => {
        await accounts.RequireActive(s, true);
        if (videoId is Guid video && consentVersion is long rev && rev > 0)
        {
            // A withdrawal may beat the first upload. Keep a tombstone even when the job never existed.
            var g = await db.Grants.FindAsync(s.BindingId, video);
            if (g == null) { g = new() { BindingId = s.BindingId, VideoId = video }; db.Grants.Add(g); }
            if (g.Version > rev) return Results.NoContent();
            g.Version = rev;
            g.Allowed = false;
            var jobs = await db.Jobs.Where(x => x.BindingId == s.BindingId && x.VideoId == video &&
                x.ConsentVersion <= rev && x.State != "CANCELLED").ToListAsync();
            foreach (var job in jobs) {
                if (job.State == "READY") { job.ProtectedResult = null; continue; }
                await Accounting.Cancel(db, job, Now);
            }
            return Results.NoContent();
        }
        var j = await Owned(s, id);
        if (j.State != "RESERVED" && j.State != "RETRY") throw new Problem(409, "ALREADY_SENT");
        await Accounting.Cancel(db, j, Now);
        return Results.NoContent();
    });
}
