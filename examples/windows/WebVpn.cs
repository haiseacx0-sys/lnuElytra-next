// .NET Framework 4.8 / WebView2. 选课接口由同目录的 Rust 子进程处理。
using System;
using System.Collections;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Linq;
using System.Text;
using System.Threading.Tasks;
using System.Web.Script.Serialization;
using System.Windows.Forms;
using Microsoft.Web.WebView2.WinForms;
using JsonObject = System.Collections.Generic.Dictionary<string, object>;

sealed class WebVpn : Form
{
    const string Portal = "https://csvpn.lingnan.edu.cn/";
    const string Ticket = "wengine_vpn_ticketcsvpn_lingnan_edu_cn";
    static readonly Color Ink = Color.FromArgb(20, 47, 66);
    static readonly Color Teal = Color.FromArgb(0, 111, 103);
    WebView2 browser;
    readonly Panel landing = new Panel { Dock = DockStyle.Fill, AutoScroll = true,
        BackColor = Color.FromArgb(242, 246, 246) };
    readonly Button vpn = ActionButton("打开学校 WebVPN");
    readonly Button alternate = ActionButton("用系统浏览器登录");
    readonly Button campus = ActionButton("教务系统登录");
    readonly TextBox student = new TextBox { MaxLength = 128, AccessibleName = "学号" };
    readonly TextBox password = new TextBox { MaxLength = 512, UseSystemPasswordChar = true, AccessibleName = "教务密码" };
    readonly Panel courses = new Panel { Dock = DockStyle.Fill, Visible = false, Padding = new Padding(24) };
    readonly Label status = new Label { Dock = DockStyle.Bottom, Height = 54, Padding = new Padding(20, 0, 20, 0),
        TextAlign = ContentAlignment.MiddleLeft, BackColor = Color.FromArgb(234, 244, 243), UseMnemonic = false };
    readonly Label title = new Label { Dock = DockStyle.Fill, ForeColor = Color.White,
        TextAlign = ContentAlignment.MiddleLeft, AutoEllipsis = true, UseMnemonic = false };
    readonly Button proceed = ActionButton("登录后进入选课");
    readonly Button external = ActionButton("用系统浏览器登录");
    readonly Button home = ActionButton("切换登录方式");
    readonly Button search = ActionButton("查询教学班");
    readonly Button select = ActionButton("确认选课");
    readonly TextBox query = new TextBox { Left = 0, Top = 7, Width = 420, MaxLength = 120 };
    readonly ListView rows = new ListView { Dock = DockStyle.Fill, FullRowSelect = true, MultiSelect = false,
        View = View.Details, HideSelection = false, HeaderStyle = ColumnHeaderStyle.Nonclickable,
        BorderStyle = BorderStyle.FixedSingle, ShowItemToolTips = true };
    readonly Label summary = new Label { Dock = DockStyle.Fill, TextAlign = ContentAlignment.MiddleLeft, UseMnemonic = false };
    readonly JavaScriptSerializer json = new JavaScriptSerializer();
    Process worker;
    string courseId;
    bool busy;
    bool ready;

    [STAThread]
    static void Main()
    {
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        Application.Run(new WebVpn());
    }

    static Button ActionButton(string caption)
    {
        var button = new Button { Text = caption, BackColor = Teal, ForeColor = Color.White,
            FlatStyle = FlatStyle.Flat, Width = 156, Height = 40, Cursor = Cursors.Hand };
        button.FlatAppearance.BorderSize = 0;
        return button;
    }

    WebVpn()
    {
        Text = "lnuElytra  ·  岭师选课";
        StartPosition = FormStartPosition.CenterScreen;
        Font = new Font("Microsoft YaHei UI", 10);
        ForeColor = Ink;
        BackColor = Color.White;
        ClientSize = new Size(1100, 760);
        MinimumSize = new Size(860, 580);
        AutoScaleMode = AutoScaleMode.Dpi;

        var header = new Panel { Dock = DockStyle.Top, Height = 68, BackColor = Ink, Padding = new Padding(22, 13, 22, 13) };
        proceed.Dock = home.Dock = external.Dock = DockStyle.Right;
        external.BackColor = Ink;
        home.Visible = false;
        header.Controls.AddRange(new Control[] { title, external, proceed, home });
        BuildLanding();
        var instructions = new Label { Text = "输入课程号或完整教学班，如 (2025-2026-2)-77101504-02",
            Dock = DockStyle.Top, Height = 42 };
        var bar = new Panel { Dock = DockStyle.Top, Height = 60 };
        search.Left = 438;
        bar.Controls.AddRange(new Control[] { query, search });
        var bottom = new Panel { Dock = DockStyle.Bottom, Height = 66, Padding = new Padding(0, 20, 0, 0) };
        select.Dock = DockStyle.Right;
        bottom.Controls.AddRange(new Control[] { summary, select });
        rows.Columns.Add("任课教师", 220);
        rows.Columns.Add("上课时间", 440);
        rows.Columns.Add("教学班 ID", 285);
        rows.Resize += delegate { rows.Columns[1].Width = Math.Max(210, rows.ClientSize.Width - 530); };
        courses.Controls.AddRange(new Control[] { rows, bar, instructions, bottom });
        Controls.AddRange(new Control[] { landing, courses, header, status });

        vpn.Click += async delegate { await Run(OpenPortal); };
        alternate.Click += async delegate { await Run(ExternalLogin); };
        campus.Click += async delegate { await Run(CampusLogin); };
        student.TextChanged += delegate { UpdateButtons(); };
        password.TextChanged += delegate { UpdateButtons(); };
        proceed.Click += async delegate { await Run(Login); };
        external.Click += async delegate { await Run(ExternalLogin); };
        search.Click += async delegate { await Run(Search); };
        select.Click += async delegate { await Run(SelectClass); };
        home.Click += delegate { ReturnHome(); };
        rows.SelectedIndexChanged += delegate { UpdateButtons(); };
        query.TextChanged += delegate { ClearRows(); };
        FormClosed += delegate { StopWorker(); password.Clear(); };
        ReturnHome();
    }

    Label Caption(string text, int top, int height, float size, Color color, bool bold)
    {
        return new Label { Text = text, Left = 30, Top = top, Width = 310, Height = height,
            Font = new Font(Font.FontFamily, size, bold ? FontStyle.Bold : FontStyle.Regular),
            ForeColor = color, UseMnemonic = false, TextAlign = ContentAlignment.MiddleLeft };
    }

    void BuildLanding()
    {
        var choices = new Panel { Width = 760, Height = 396 };
        var remote = new Panel { Width = 370, Height = choices.Height, BackColor = Teal };
        var local = new Panel { Left = 390, Width = 370, Height = choices.Height, BackColor = Color.White };
        var mint = Color.FromArgb(215, 242, 235);
        var grey = Color.FromArgb(70, 97, 104);
        vpn.SetBounds(30, 246, 310, 50);
        vpn.ForeColor = Teal;
        vpn.BackColor = Color.White;
        alternate.SetBounds(30, 308, 310, 50);
        alternate.FlatAppearance.BorderSize = 1;
        alternate.FlatAppearance.BorderColor = mint;
        remote.Controls.AddRange(new Control[] {
            Caption("校外推荐", 24, 30, 11, Color.FromArgb(255, 221, 150), true),
            Caption("WebVPN 登录", 59, 52, 21, Color.White, true),
            Caption("csvpn.lingnan.edu.cn", 117, 28, 11, mint, false),
            Caption("在学校网页完成统一认证或账号登录，\n再点击“登录后进入选课”。", 156, 68, 10, Color.White, false),
            vpn, alternate
        });
        student.SetBounds(30, 151, 310, 32);
        password.SetBounds(30, 225, 310, 32);
        student.Font = password.Font = new Font(Font.FontFamily, 12);
        campus.SetBounds(30, 308, 310, 50);
        local.Controls.AddRange(new Control[] {
            Caption("校内使用", 24, 30, 11, Teal, true),
            Caption("教务系统直连", 59, 52, 21, Ink, true),
            Caption("学号", 114, 30, 10, grey, false), student,
            Caption("正方教务密码", 188, 30, 10, grey, false), password,
            Caption("原教务地址使用 HTTP，仅限可信校园网。", 259, 40, 9, grey, false), campus
        });
        choices.Controls.AddRange(new Control[] { remote, local });
        landing.Controls.Add(choices);
        landing.Layout += delegate {
            var position = new Point(Math.Max(0, (landing.ClientSize.Width - choices.Width) / 2),
                Math.Max(0, (landing.ClientSize.Height - choices.Height) / 2));
            if (choices.Location != position) choices.Location = position;
        };
    }

    async Task CampusLogin()
    {
        if (student.Text.Trim().Length == 0 || password.Text.Length == 0) return;
        var payload = json.Serialize(new [] { student.Text.Trim(), password.Text });
        password.Clear();
        status.Text = "正在直连正方教务系统…";
        await Connect("campus " + payload, "教务直连");
    }

    async Task OpenPortal()
    {
        password.Clear();
        student.Clear();
        AcceptButton = null;
        landing.Visible = false;
        home.Visible = proceed.Visible = external.Visible = true;
        title.Text = "lnuElytra    /    学校 WebVPN";
        status.Text = "正在打开学校 WebVPN…";
        try { await InitializePortal(); }
        catch (Exception) {
            if (IsDisposed) return;
            ClosePortal();
            status.Text = "无法启动内置网页。请点“用系统浏览器登录”，或安装、更新 WebView2 运行时。";
        }
    }

    async Task InitializePortal()
    {
        var view = new WebView2 { Dock = DockStyle.Fill };
        browser = view;
        browser.CreationProperties = new CoreWebView2CreationProperties {
            UserDataFolder = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "lnuElytra", "WebView2"),
            IsInPrivateModeEnabled = true
        };
        Controls.Add(browser);
        browser.BringToFront();
        await browser.EnsureCoreWebView2Async();
        if (IsDisposed || browser != view) return;
        var core = browser.CoreWebView2;
        core.Settings.IsPasswordAutosaveEnabled = false;
        core.Settings.IsGeneralAutofillEnabled = false;
        core.Settings.IsWebMessageEnabled = false;
        core.Settings.AreHostObjectsAllowed = false;
        core.SourceChanged += delegate {
            if (browser == view && !courses.Visible && browser.Source != null)
                title.Text = "lnuElytra    /    " + browser.Source.GetLeftPart(UriPartial.Authority);
        };
        core.NewWindowRequested += (s, e) => {
            e.Handled = true;
            Uri link;
            if (Uri.TryCreate(e.Uri, UriKind.Absolute, out link) && link.Scheme == "https")
                core.Navigate(link.AbsoluteUri);
        };
        core.NavigationCompleted += (s, e) => {
            if (browser == view && !e.IsSuccess && !courses.Visible && ready)
                status.Text = "网页加载失败。请检查网络，点击右键重新加载。";
        };
        ready = true;
        core.ProcessFailed += (s, e) => {
            if (IsDisposed || browser != view) return;
            if (e.ProcessFailedKind == Microsoft.Web.WebView2.Core.CoreWebView2ProcessFailedKind.BrowserProcessExited
                || e.ProcessFailedKind == Microsoft.Web.WebView2.Core.CoreWebView2ProcessFailedKind.RenderProcessExited) {
                ready = false;
                if (!courses.Visible) {
                    browser.Visible = false;
                    status.Text = "内置浏览器已中断，请点击右上角“用系统浏览器登录”。";
                    UpdateButtons();
                }
            }
        };
        core.Navigate(Portal);
        status.Text = "请在学校页面完成登录和验证。看到资源列表后，点击右上角“登录后进入选课”。";
    }

    void UpdateButtons()
    {
        vpn.Enabled = alternate.Enabled = !busy;
        student.Enabled = password.Enabled = !busy;
        campus.Enabled = !busy && student.Text.Trim().Length > 0 && password.Text.Length > 0;
        campus.BackColor = campus.Enabled ? Teal : Color.FromArgb(219, 231, 232);
        proceed.Enabled = ready && !busy;
        external.Enabled = !busy;
        query.Enabled = home.Enabled = !busy;
        search.Enabled = !busy && query.Text.Trim().Length != 0;
        select.Enabled = !busy && rows.SelectedIndices.Count == 1;
    }

    async Task Run(Func<Task> action)
    {
        if (busy) return;
        busy = true;
        UpdateButtons();
        try { await action(); }
        catch (Exception)
        {
            if (IsDisposed) return;
            ReturnHome();
            status.Text = "连接中断。请确认已完整解压程序。若刚提交过选课，请先在教务系统核对结果。";
        }
        finally
        {
            busy = false;
            if (!IsDisposed) UpdateButtons();
        }
    }

    void StartWorker()
    {
        StopWorker();
        worker = Process.Start(new ProcessStartInfo {
            FileName = Path.Combine(AppDomain.CurrentDomain.BaseDirectory, "csvpn-desktop.exe"),
            UseShellExecute = false, RedirectStandardInput = true, RedirectStandardOutput = true,
            StandardOutputEncoding = new UTF8Encoding(false), CreateNoWindow = true
        });
    }

    void StopWorker()
    {
        if (worker == null) return;
        var child = worker;
        worker = null;
        try {
            child.StandardInput.Close();
            if (!child.WaitForExit(150)) child.Kill();
        }
        catch (IOException) { }
        catch (InvalidOperationException) { }
        finally { child.Dispose(); }
    }

    async Task<JsonObject> Request(string command)
    {
        if (command.IndexOfAny(new[] { '\r', '\n' }) >= 0) throw new InvalidDataException();
        var bytes = Encoding.UTF8.GetBytes(command + "\n");
        try {
            await worker.StandardInput.BaseStream.WriteAsync(bytes, 0, bytes.Length);
            await worker.StandardInput.BaseStream.FlushAsync();
        } finally { Array.Clear(bytes, 0, bytes.Length); }
        var reply = await worker.StandardOutput.ReadLineAsync();
        if (reply == null) throw new EndOfStreamException();
        var data = json.Deserialize<JsonObject>(reply);
        if (data.ContainsKey("error"))
        {
            if (data.ContainsKey("expired") && courses.Visible) ReturnHome();
            status.Text = (string)data["error"];
            return null;
        }
        return data;
    }

    async Task Login()
    {
        var location = browser.Source;
        if (location == null || location.GetLeftPart(UriPartial.Authority) != Portal.TrimEnd('/')
            || location.AbsolutePath.TrimEnd('/') == "/login")
        {
            status.Text = "请先完成学校认证，等待浏览器返回 WebVPN 门户。";
            return;
        }
        var cookies = await browser.CoreWebView2.CookieManager.GetCookiesAsync(Portal);
        var ticket = cookies.FirstOrDefault(c => c.Name == Ticket && !String.IsNullOrEmpty(c.Value));
        if (ticket == null) { status.Text = "未找到本次 WebVPN 登录，请回到门户重新登录。"; return; }
        await Connect("login " + ticket.Value, "WebVPN");
    }

    async Task ExternalLogin()
    {
        password.Clear();
        student.Clear();
        using (var dialog = new Form { Text = "使用本人的 WebVPN 会话", ClientSize = new Size(610, 285),
            Font = Font, StartPosition = FormStartPosition.CenterParent, FormBorderStyle = FormBorderStyle.FixedDialog,
            MinimizeBox = false, MaximizeBox = false, BackColor = Color.White })
        {
            var link = new LinkLabel { Text = "打开学校 WebVPN    " + Portal, AutoSize = true, Left = 22, Top = 20 };
            link.LinkClicked += delegate {
                try { Process.Start(new ProcessStartInfo(Portal) { UseShellExecute = true }); }
                catch { MessageBox.Show(dialog, "请在浏览器中手动打开 " + Portal); }
            };
            var hint = new Label { Left = 22, Top = 58, Width = 566, Height = 108, UseMnemonic = false,
                Text = "在系统浏览器中登录并打开教务系统。按 F12，在“应用”中的 Cookie 里找到学校 WebVPN 域名下的这一项：\n"
                    + Ticket + "\n仅在本机粘贴它的值。不要输入密码、整段 Cookie 或向他人发送票据。" };
            var input = new TextBox { Left = 22, Top = 164, Width = 566, UseSystemPasswordChar = true, MaxLength = 4096 };
            var ok = ActionButton("验证并进入选课");
            ok.Left = 432; ok.Top = 221; ok.DialogResult = DialogResult.OK;
            var cancel = new Button { Left = 310, Top = 221, Text = "取消", Width = 110, Height = 40, DialogResult = DialogResult.Cancel };
            dialog.Controls.AddRange(new Control[] { link, hint, input, ok, cancel });
            dialog.CancelButton = cancel;
            if (dialog.ShowDialog(this) != DialogResult.OK) return;
            string value = input.Text.Trim();
            input.Clear();
            if (value.Length == 0) { status.Text = "未输入会话票据。"; return; }
            await Connect("login " + value, "WebVPN");
        }
    }

    async Task Connect(string command, string method)
    {
        if (method == "WebVPN") status.Text = "正在通过 WebVPN 验证教务登录状态…";
        StartWorker();
        var data = await Request(command);
        if (data == null) { StopWorker(); return; }
        var user = (string)data["user"];
        title.Text = "lnuElytra    /    " + method + "    ·    已登录    " +
            (user.Length > 4 ? "****" + user.Substring(user.Length - 4) : "****");
        if (browser != null) browser.Visible = false;
        student.Clear();
        landing.Visible = proceed.Visible = external.Visible = false;
        courses.Visible = home.Visible = true;
        AcceptButton = search;
        status.Text = "请核对课程号、教师和上课时间。查询不会提交选课。";
        ClearRows();
        BeginInvoke(new Action(() => query.Focus()));
    }

    void ClosePortal()
    {
        ready = false;
        var old = browser;
        browser = null;
        if (old == null) return;
        Controls.Remove(old);
        old.Dispose();
    }

    void ReturnHome()
    {
        StopWorker();
        ClosePortal();
        ClearRows();
        query.Clear();
        password.Clear();
        student.Clear();
        courses.Visible = home.Visible = proceed.Visible = external.Visible = false;
        landing.Visible = true;
        AcceptButton = campus;
        title.Text = "lnuElytra    /    岭师选课";
        status.Text = "校外请选择 WebVPN。两种方式使用独立会话，切换时会清空上次的查询结果。";
        UpdateButtons();
    }

    void ClearRows()
    {
        rows.Items.Clear();
        courseId = null;
        summary.Text = "请选择一行教学班";
        UpdateButtons();
    }

    async Task Search()
    {
        ClearRows();
        status.Text = "正在查询教学班…";
        var data = await Request("search " + query.Text.Trim());
        if (data == null) return;
        courseId = (string)data["course"];
        foreach (JsonObject row in (IEnumerable)data["rows"])
        {
            var item = new ListViewItem(new[] { (string)row["teacher"], (string)row["time"], (string)row["id"] });
            item.ToolTipText = String.Join("    ", item.SubItems.Cast<ListViewItem.ListViewSubItem>().Select(s => s.Text));
            rows.Items.Add(item);
        }
        summary.Text = "课程号    " + courseId + "       /       " + rows.Items.Count + " 个教学班";
        status.Text = rows.Items.Count == 0 ? "未查到教学班。请核对课程号和选课时间。"
            : "显示首个匹配课程的教学班。请选择一行，再点击“确认选课”。";
    }

    async Task SelectClass()
    {
        if (rows.SelectedItems.Count != 1) return;
        var item = rows.SelectedItems[0];
        var detail = "课程号    " + courseId + "\n教师        " + item.Text + "\n时间        " + item.SubItems[1].Text
            + "\n教学班    " + item.SubItems[2].Text + "\n\n向学校提交这一次选课申请吗？";
        if (MessageBox.Show(this, detail, "核对选课信息", MessageBoxButtons.YesNo, MessageBoxIcon.Question,
            MessageBoxDefaultButton.Button2) != DialogResult.Yes) return;
        int index = item.Index;
        ClearRows();
        status.Text = "已发送选课申请，请等待教务系统回复…";
        var data = await Request("select " + index);
        if (data == null) return;
        status.Text = ((bool)data["success"] ? "选课成功。请在已选课程中核对。" : "选课未成功。")
            + (string)data["message"];
    }
}
