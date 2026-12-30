using Microsoft.OpenApi;

namespace EnglishWei;

public record SessionData(Guid TesterId, Guid BindingId, int Version, string Token);
public record QuotaData(string Feature, int Limit, int Used, int Reserved, DateTimeOffset ResetAt);
public record AccountData(Guid TesterId, Guid BindingId, int Version, List<QuotaData> Quotas);
public record ApiError(string Error, DateTimeOffset? ResetAt = null, string? Trace = null);
public record Waiting(Guid JobId, string Status, DateTimeOffset RetryAt);
public record WordInfo(string Text, int Occurrence, string MeaningZh, string Lemma, string Pos, string SenseKey);
public record DescriptionData(Guid JobId, string Level, string English, string Chinese,
    List<WordInfo> Words, List<WordInfo> Phrases);
public record WordAssessment(int Index, string Text, string? Score, List<string> Issues);
public record AssessmentData(Guid JobId, string Status, string Detail, List<WordAssessment> Words, int? Score = null);
public record CueData(long StartMs, long EndMs, string English);
public record CaptionStatusData(bool Asr, bool Translation);
public record CaptionData(Guid JobId, string Status, List<CueData> Cues);
public record TranslationData(Guid JobId, string Status, string Chinese);

public record AssessmentRequest(Guid RequestId, long Revision, string TargetType, string English, string Audio)
{
    public Input Parse() => new SpeechRequest(RequestId, Revision, TargetType, English, Audio, null, null, 0, null)
        .Parse("ASSESS");
}
public record CaptionRequest(Guid RequestId, long Revision, Guid VideoId, long ConsentVersion, string Audio)
{
    public Input Parse() => new SpeechRequest(RequestId, Revision, null, null, Audio, null, VideoId, ConsentVersion, null)
        .Parse("ASR");
}
public record TranslationRequest(Guid RequestId, long Revision, string Source, int? Line, string English,
    Guid? VideoId = null, long ConsentVersion = 0)
{
    public Input Parse() => new SpeechRequest(RequestId, Revision, null, English, null, Source, VideoId, ConsentVersion, Line)
        .Parse("TRANSLATE");
}

internal static class ApiContract
{
    public static void AddMobileContract(this IServiceCollection services) =>
        services.AddOpenApi(o => o.AddDocumentTransformer((doc, context, ct) => {
            doc.Info.Title = "拾语味 M2 内测 API";
            doc.Servers = [];
            doc.Components ??= new();
            doc.Components.SecuritySchemes = new Dictionary<string, IOpenApiSecurityScheme> {
                ["Mobile"] = new OpenApiSecurityScheme { Type = SecuritySchemeType.Http, Scheme = "bearer" }
            };
            foreach (var (path, item) in doc.Paths)
            {
                if (!path.StartsWith("/v1/") || path.StartsWith("/v1/beta/") || item.Operations == null) continue;
                foreach (var op in item.Operations.Values)
                    op.Security = [new OpenApiSecurityRequirement { [new OpenApiSecuritySchemeReference("Mobile", doc)] = [] }];
            }
            return Task.CompletedTask;
        }));

    public static RouteHandlerBuilder JobResponses<T>(this RouteHandlerBuilder endpoint) =>
        endpoint.Produces<T>().Produces<Waiting>(202).Produces<ApiError>(400).Produces<ApiError>(401)
            .Produces<ApiError>(403).Produces<ApiError>(404).Produces<ApiError>(409).Produces<ApiError>(410)
            .Produces<ApiError>(422).Produces<ApiError>(429).Produces<ApiError>(503);
}
