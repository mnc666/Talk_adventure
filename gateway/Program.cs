using System.Net;
using System.Text.Json.Nodes;
using System.Threading.RateLimiting;
using Microsoft.AspNetCore.HttpOverrides;
using EnglishWei;
using Microsoft.AspNetCore.DataProtection;
using Microsoft.AspNetCore.Identity;
using Microsoft.AspNetCore.RateLimiting;
using Microsoft.EntityFrameworkCore;

var builder = WebApplication.CreateBuilder(args);
builder.Configuration.AddKeyPerFile("/run/secrets", optional: true);
var cfg = builder.Configuration;
var isDev = builder.Environment.IsDevelopment();
if (cfg["TrustedProxy"] is { Length: > 0 } trusted)
{
    var address = IPAddress.Parse(trusted);
    builder.Services.Configure<ForwardedHeadersOptions>(o => {
        o.ForwardedHeaders = ForwardedHeaders.XForwardedFor | ForwardedHeaders.XForwardedProto;
        o.ForwardLimit = 1;
        o.KnownIPNetworks.Clear();
        o.KnownProxies.Clear();
        o.KnownProxies.Add(address);
    });
}
builder.Logging.AddFilter("Microsoft.EntityFrameworkCore.Database.Command", LogLevel.None);
builder.Logging.AddFilter("Microsoft.AspNetCore.Hosting.Diagnostics", LogLevel.Warning);
builder.Logging.AddFilter("System.Net.Http.HttpClient", LogLevel.Warning);
builder.WebHost.ConfigureKestrel(k => k.Limits.MaxRequestBodySize = 6_000_000);
var connection = cfg.GetConnectionString("Beta");
if (string.IsNullOrWhiteSpace(connection) && cfg["DbPassword"] is { } dbPassword)
    connection = new Npgsql.NpgsqlConnectionStringBuilder {
        Host = "database", Database = "englishwei", Username = "englishwei",
        Password = dbPassword.Trim(), MaxPoolSize = 12
    }.ConnectionString;
if (string.IsNullOrWhiteSpace(connection)) throw new InvalidOperationException("Configure ConnectionStrings__Beta");
var secret = cfg["AdapterSecret"]?.Trim();
if (secret == null || secret.Length < 32) throw new InvalidOperationException("Configure AdapterSecret");
builder.Services.AddDbContext<BetaDb>(opt => opt.UseNpgsql(connection));
builder.Services.AddDataProtection().SetApplicationName("EnglishWei.Beta")
    .PersistKeysToFileSystem(new DirectoryInfo(cfg["KeyPath"] ?? Path.Combine(AppContext.BaseDirectory, "keys")));
builder.Services.AddIdentity<IdentityUser, IdentityRole>(o => {
    o.Password.RequiredLength = 14;
    o.Lockout.MaxFailedAccessAttempts = 5;
}).AddEntityFrameworkStores<BetaDb>();
builder.Services.ConfigureApplicationCookie(o => {
    o.LoginPath = "/admin/login";
    o.Cookie.SecurePolicy = isDev ? CookieSecurePolicy.SameAsRequest : CookieSecurePolicy.Always;
    o.Cookie.SameSite = SameSiteMode.Strict;
    o.ExpireTimeSpan = TimeSpan.FromHours(4);
});
builder.Services.AddAuthorization(o => o.AddPolicy("Admin", p => p.RequireRole("Admin")));
builder.Services.AddRazorPages(o => {
    o.Conventions.AuthorizeFolder("/Admin", "Admin");
    o.Conventions.AllowAnonymousToPage("/Admin/Login");
});
builder.Services.AddSingleton(TimeProvider.System);
builder.Services.AddAntiforgery(o => o.Cookie.SecurePolicy = isDev ? CookieSecurePolicy.SameAsRequest : CookieSecurePolicy.Always);
builder.Services.AddScoped<Accounts>();
builder.Services.AddScoped<Jobs>();
builder.Services.AddHostedService<Retention>();
builder.Services.AddHttpClient<Adapter>(c => {
    c.BaseAddress = new Uri(cfg["AdapterUrl"] ?? "http://127.0.0.1:8788/");
    c.DefaultRequestHeaders.Authorization = new("Bearer", secret);
    c.Timeout = TimeSpan.FromSeconds(165);
}).ConfigurePrimaryHttpMessageHandler(() => new SocketsHttpHandler { AllowAutoRedirect = false, UseProxy = false });
builder.Services.AddMobileContract();
builder.Services.AddRateLimiter(o => {
    o.AddPolicy("activate", ctx => RateLimitPartition.GetFixedWindowLimiter(
        ctx.Connection.RemoteIpAddress?.ToString() ?? "unknown",
        _ => new FixedWindowRateLimiterOptions { PermitLimit = 20, Window = TimeSpan.FromMinutes(1) }));
    o.AddConcurrencyLimiter("uploads", opt => { opt.PermitLimit = 3; opt.QueueLimit = 4; });
    o.AddConcurrencyLimiter("asr", opt => { opt.PermitLimit = 1; opt.QueueLimit = 3; });
    o.OnRejected = async (context, ct) => {
        context.HttpContext.Response.StatusCode = 429;
        context.HttpContext.Response.Headers.RetryAfter = "30";
        await context.HttpContext.Response.WriteAsJsonAsync(new { error = "RATE_LIMITED" }, ct);
    };
});
var app = builder.Build();
using (var scope = app.Services.CreateScope())
{
    var services = scope.ServiceProvider;
    var db = services.GetRequiredService<BetaDb>();
    if (args.Contains("--migrate"))
    {
        await db.Database.MigrateAsync();
        return;
    }
    if (!Microsoft.EntityFrameworkCore.EF.IsDesignTime && cfg["AdminPassword"]?.Trim() is { Length: > 0 } password)
    {
        var roles = services.GetRequiredService<RoleManager<IdentityRole>>();
        var users = services.GetRequiredService<UserManager<IdentityUser>>();
        if (!await roles.RoleExistsAsync("Admin")) await roles.CreateAsync(new("Admin"));
        if (await users.FindByNameAsync("admin") == null)
        {
            var user = new IdentityUser("admin");
            if (!(await users.CreateAsync(user, password)).Succeeded || !(await users.AddToRoleAsync(user, "Admin")).Succeeded)
                throw new InvalidOperationException("Admin initialization failed. Check password policy.");
        }
    }
}

if (!string.IsNullOrEmpty(cfg["TrustedProxy"])) app.UseForwardedHeaders();
app.Use(async (ctx, next) => {
    if (!isDev && !ctx.Request.IsHttps && ctx.Request.Path != "/health")
    {
        ctx.Response.StatusCode = StatusCodes.Status400BadRequest;
        return;
    }
    ctx.Response.Headers.CacheControl = "no-store";
    ctx.Response.Headers["X-Content-Type-Options"] = "nosniff";
    ctx.Response.Headers["X-Frame-Options"] = "DENY";
    try { await next(); }
    catch (Exception e) when (!ctx.Response.HasStarted)
    {
        var problem = e switch {
            Problem p => p,
            BadHttpRequestException b => new Problem(b.StatusCode, "BAD_REQUEST"),
            InvalidDataException or System.Text.Json.JsonException => new Problem(400, "BAD_REQUEST"),
            _ => new Problem(500, "INTERNAL_ERROR")
        };
        if (problem.Status == 500)
            app.Logger.LogError("API failure {Trace} {Category}", ctx.TraceIdentifier, e.GetType().Name);
        ctx.Response.StatusCode = problem.Status;
        if (problem.ResetAt is DateTimeOffset reset)
            ctx.Response.Headers.RetryAfter = Math.Max(1, (int)Math.Ceiling((reset-DateTimeOffset.UtcNow).TotalSeconds)).ToString();
        await ctx.Response.WriteAsJsonAsync(new { error = problem.Code, resetAt = problem.ResetAt, trace = ctx.TraceIdentifier });
    }
});
app.UseRateLimiter();
app.UseAuthentication();
app.UseAuthorization();
app.MapRazorPages();
app.MapGet("/health", async (BetaDb db) => await db.Database.CanConnectAsync() ? Results.Ok() : Results.StatusCode(503));
if (isDev) app.MapOpenApi();
app.MapPost("/v1/beta/activate", (Activation input, Accounts a) => a.Activate(input))
    .Produces<ApiError>(400).Produces<ApiError>(401).Produces<ApiError>(409).Produces<ApiError>(429)
    .RequireRateLimiting("activate");
app.MapPost("/v1/beta/refresh", (Refresh input, Accounts a) => a.RefreshSession(input))
    .Produces<ApiError>(400).Produces<ApiError>(401).Produces<ApiError>(409).Produces<ApiError>(429)
    .RequireRateLimiting("activate");

var api = app.MapGroup("/v1");
api.AddEndpointFilter(async (ctx, next) => {
    var http = ctx.HttpContext;
    var account = http.RequestServices.GetRequiredService<Accounts>();
    http.Items["session"] = await account.Authenticate(http);
    return await next(ctx);
});
static UserSession Who(HttpContext ctx) => (UserSession)ctx.Items["session"]!;
api.MapGet("/me", (HttpContext ctx, Accounts a) => a.Me(Who(ctx))).Produces<ApiError>(401);
api.MapPost("/explorations/describe", async (HttpContext ctx, Jobs jobs) =>
    await jobs.Start(Who(ctx), await Input.Photo(ctx.Request)))
    .Accepts<PhotoForm>("multipart/form-data").JobResponses<DescriptionData>().RequireRateLimiting("uploads");
api.MapPost("/pronunciation/assess", (AssessmentRequest data, HttpContext ctx, Jobs jobs) =>
    jobs.Start(Who(ctx), data.Parse())).JobResponses<AssessmentData>().RequireRateLimiting("uploads");
api.MapGet("/captions/status", async (Adapter adapter) =>
{
    // Configuration only. No recording, job, quota reservation or supplier request.
    ProviderReply reply;
    try { reply = await adapter.Send("CAPTION_STATUS", new JsonObject()); }
    catch (Exception e) when (e is HttpRequestException or IOException or TaskCanceledException
                              or System.Text.Json.JsonException)
    {
        throw new Problem(503, "SERVICE_UNAVAILABLE");
    }
    if (reply.Status != 200 ||
        reply.Data["asr"] is not JsonValue asr || !asr.TryGetValue<bool>(out var configured) ||
        reply.Data["translation"] is not JsonValue translation || !translation.TryGetValue<bool>(out var translated))
        throw new Problem(503, "SERVICE_UNAVAILABLE");
    return new CaptionStatusData(configured, translated);
}).Produces<ApiError>(401).Produces<ApiError>(503);
api.MapPost("/captions/transcribe", (CaptionRequest data, HttpContext ctx, Jobs jobs) =>
    jobs.Start(Who(ctx), data.Parse())).JobResponses<CaptionData>().RequireRateLimiting("asr");
api.MapPost("/captions/translate", (TranslationRequest data, HttpContext ctx, Jobs jobs) =>
    jobs.Start(Who(ctx), data.Parse())).JobResponses<TranslationData>().RequireRateLimiting("uploads");
api.MapGet("/jobs/by-request/{kind}/{requestId:guid}", (string kind, Guid requestId, HttpContext ctx, Jobs jobs) =>
    jobs.Find(Who(ctx), kind, requestId)).JobResponses<object>().WithDescription("Returns the existing result in the original operation format.").RequireRateLimiting("uploads");
api.MapGet("/jobs/{id:guid}", (Guid id, HttpContext ctx, Jobs jobs) =>
    jobs.Get(Who(ctx), id)).JobResponses<object>().WithDescription("Returns the result in the original operation format.").RequireRateLimiting("uploads");
api.MapDelete("/jobs/{id:guid}", (Guid id, Guid? videoId, long? consentVersion, HttpContext ctx, Jobs jobs) =>
    jobs.Cancel(Who(ctx), id, videoId, consentVersion)).Produces(204).Produces<ApiError>(401).Produces<ApiError>(404).Produces<ApiError>(409);
await app.RunAsync();

public sealed record PhotoForm(IFormFile Image, string Level, Guid ClientRequestId);
