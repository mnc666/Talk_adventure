using Microsoft.AspNetCore.Identity;
using Microsoft.AspNetCore.Mvc;
using Microsoft.AspNetCore.Mvc.RazorPages;
using Microsoft.EntityFrameworkCore;

namespace EnglishWei.Pages.Admin;

public class LoginModel(SignInManager<IdentityUser> signIn) : PageModel
{
    public async Task<IActionResult> OnPostAsync(string name, string password)
    {
        if (!string.IsNullOrWhiteSpace(name) && !string.IsNullOrEmpty(password) &&
            (await signIn.PasswordSignInAsync(name, password, false, lockoutOnFailure: true)).Succeeded)
            return Redirect("/admin");
        ModelState.AddModelError("", "登录未成功。请核对账号和密码，连续失败后请稍后再试。");
        return Page();
    }
    public async Task<IActionResult> OnPostLogoutAsync()
    {
        await signIn.SignOutAsync();
        return Redirect("/admin/login");
    }
}

public class InviteModel(BetaDb db, Accounts accounts) : PageModel
{
    public record Entry(string Label, string Mask, string State, DateTimeOffset Expires);
    public List<Entry> Rows { get; set; } = [];
    public List<string>? Codes { get; set; }
    public async Task OnGetAsync()
    {
        var now = accounts.Now;
        Rows = await (from i in db.Invites join t in db.Testers on i.TesterId equals t.Id
            orderby i.Expires descending
            select new Entry(t.Label, i.Mask, !t.Enabled ? "已停用" : i.Consumed != null ? "已使用" :
                i.Expires <= now ? "已失效" : "待激活", i.Expires)).Take(200).ToListAsync();
    }
    public async Task OnPostAsync(string label, int count, int vision, int speech, int caption)
    {
        if (ModelState.IsValid)
        {
            try {
                Codes = await accounts.Create(User.Identity!.Name!, label, count, new(vision, speech, caption));
            }
            catch (DbUpdateException) { ModelState.AddModelError("", "请使用未占用的人员标识，本批未发放。"); }
            catch (Problem) { ModelState.AddModelError("", "请检查人数、标识和每日限额。"); }
        }
        await OnGetAsync();
    }
}

public class DevicesModel(BetaDb db, Accounts accounts) : PageModel
{
    public record Entry(Guid Id, string Label, string State, int Version);
    public List<Entry> Rows { get; set; } = [];
    public string? Result { get; set; }
    public async Task OnGetAsync() => Rows = await db.Testers.OrderBy(t => t.Label)
        .Select(t => new Entry(t.Id, t.Label, !t.Enabled ? "已停用" :
            db.Bindings.Any(b => b.TesterId == t.Id && b.RevokedAt == null) ? "已绑定" : "未绑定",
            t.Version)).ToListAsync();
    public async Task OnPostAsync(string selection, string operation, bool confirm)
    {
        var pair = selection?.Split('/');
        if (ModelState.IsValid && confirm && pair?.Length == 2 && Guid.TryParse(pair[0], out var id) &&
            int.TryParse(pair[1], out var version) && operation is "disable" or "reset")
        {
            var code = await accounts.Reset(User.Identity!.Name!, id, operation == "disable", version);
            Result = code == null ? "已停用" : "新邀请码仅显示一次，请复制保存　" + code;
        }
        else ModelState.AddModelError("", "请确认换机说明和人员。");
        await OnGetAsync();
    }
}

public class UsageModel(BetaDb db, Accounts accounts) : PageModel
{
    public record Usage(string Label, string Feature, int Used, int Reserved, int Limit, string Zone);
    public record ErrorRow(string Label, string Kind, string State, string? Issue, DateTimeOffset At);
    public List<Tester> Testers { get; set; } = [];
    public List<Usage> Rows { get; set; } = [];
    public List<ErrorRow> Errors { get; set; } = [];
    public async Task OnGetAsync()
    {
        Testers = await db.Testers.AsNoTracking().OrderBy(t => t.Label).ToListAsync();
        var policies = await db.Policies.AsNoTracking().ToListAsync();
        var start = DateOnly.FromDateTime(accounts.Now.UtcDateTime.AddDays(-1));
        var days = await db.Days.AsNoTracking().Where(x => x.Day >= start).ToListAsync();
        foreach (var t in Testers)
        foreach (var p in policies.Where(x => x.TesterId == t.Id))
        {
            var date = accounts.Period(p.Zone).Day;
            var usage = days.SingleOrDefault(x => x.TesterId == t.Id && x.Day == date && x.Feature == p.Feature);
            Rows.Add(new(t.Label, p.Feature switch { "SPEECH" => "评测", "VISION" => "识图", _ => "字幕" },
                usage?.Used ?? 0, usage?.Reserved ?? 0, p.Limit, p.Zone));
        }
        Errors = await (from j in db.Jobs join t in db.Testers on j.TesterId equals t.Id
            where j.Issue != null orderby j.Updated descending
            select new ErrorRow(t.Label, j.Kind, j.State, j.Issue, j.Updated)).Take(100).ToListAsync();
    }
    public async Task<IActionResult> OnPostAsync(Guid id, int vision, int speech, int caption)
    {
        if (ModelState.IsValid)
        {
            await accounts.SetLimits(User.Identity!.Name!, id, new(vision, speech, caption));
            return Redirect("/admin/usage");
        }
        await OnGetAsync();
        return Page();
    }
}
