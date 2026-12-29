using System.Text.Json;
using System.Text.Json.Nodes;

namespace EnglishWei;

public sealed record Input(string Kind, Guid RequestId, JsonObject Payload, long Revision = 1,
    Guid? VideoId = null, long ConsentVersion = 0, int? Line = null)
{
    public string Fingerprint() => Accounts.Digest($"{Kind}/{Revision}/{VideoId}/{ConsentVersion}/{Line}/{Payload.ToJsonString()}");
    public string? Feature => Kind switch {
        "VISION" => "VISION", "ASSESS" => "SPEECH", "ASR" => "CAPTION", _ => null
    };

    public static async Task<Input> Photo(HttpRequest request)
    {
        if (!request.HasFormContentType) throw new Problem(415, "BAD_IMAGE");
        var form = await request.ReadFormAsync();
        if (form.Files.Count != 1 || form.Count != 2 || form.Files["image"] is not { } file ||
            file.Length is < 4 or > 5_000_000 || file.ContentType != "image/jpeg" ||
            !Guid.TryParse(form["clientRequestId"], out Guid id) || id == Guid.Empty ||
            form["level"].ToString() is not ("BASIC" or "INTERMEDIATE" or "ADVANCED"))
            throw new Problem(400, "BAD_IMAGE");
        using var buffer = new MemoryStream((int)file.Length);
        await file.CopyToAsync(buffer);
        var bytes = buffer.GetBuffer();
        if (bytes[0] != 255 || bytes[1] != 216) throw new Problem(415, "BAD_IMAGE");
        return new("VISION", id, new() { ["image"] = Convert.ToBase64String(bytes, 0, (int)file.Length),
            ["level"] = form["level"].ToString() });
    }
}

public record SpeechRequest(Guid RequestId, long Revision, string? TargetType, string? English,
    string? Audio, string? Source, Guid? VideoId, long ConsentVersion, int? Line)
{
    public Input Parse(string operation)
    {
        if (RequestId == Guid.Empty || Revision < 1) throw new Problem(400, "INVALID_REQUEST");
        var body = new JsonObject();
        if (operation != "ASR")
        {
            if (string.IsNullOrWhiteSpace(English) || English.Length > 1500) throw new Problem(400, "BAD_TEXT");
            body["english"] = English;
        }
        if (operation == "ASSESS")
        {
            if (TargetType is not ("WORD" or "PHRASE" or "SENTENCE" or "PASSAGE") ||
                English!.IndexOfAny(['[',']','\r','\n']) >= 0) throw new Problem(400, "BAD_TARGET");
            body["targetType"] = TargetType;
        }
        if (operation is "ASSESS" or "ASR")
        {
            if (Audio == null || Audio.Length > 5_400_000) throw new Problem(422, "INVALID_AUDIO");
            byte[] bytes;
            try { bytes = Convert.FromBase64String(Audio); } catch (FormatException) { throw new Problem(422, "INVALID_AUDIO"); }
            if (bytes.Length is < 45 or > 4_020_000 || !bytes.AsSpan(0, 4).SequenceEqual("RIFF"u8) ||
                !bytes.AsSpan(8, 4).SequenceEqual("WAVE"u8)) throw new Problem(422, "INVALID_AUDIO");
            body["audio"] = Audio;
        }
        else
        {
            if (Source is not ("LINE" or "TRANSLATE") || Line is not (>= 0 and <= 999))
                throw new Problem(400, "BAD_LINE");
            operation = Source;
        }
        if (operation is "ASR" or "TRANSLATE")
        {
            if (VideoId == null || VideoId == Guid.Empty || ConsentVersion < 1)
                throw new Problem(403, "CONSENT_REQUIRED");
            return new(operation, RequestId, body, Revision, VideoId, ConsentVersion, Line);
        }
        return new(operation, RequestId, body, Revision, Line: Line);
    }
}
