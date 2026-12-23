package app.lnuelytra.campus;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.*;
import android.webkit.*;
import android.widget.*;
import java.util.List;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private static final int INK=0xff12333b, MUTED=0xff506871, TEAL=0xff006d64, PALE=0xffdef2ed;
    private static final int WHITE=0xffffffff, BG=0xfff2f6f6, GOLD=0xffffcf81, WARN=0xff9b431d;
    private static final int HOME=0, LOGIN=1, COURSES=2;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private FrameLayout root;
    private LinearLayout login, results;
    private Button enter, submitSearch, openOffice;
    private TextView host, hint, message;
    private ProgressBar loading;
    private EditText query;
    private WebView web;
    private CookieManager jar;
    private SchoolHttp http;
    private CourseClient client;
    private boolean vpn, busy;
    private int screen, generation;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((view, insets) -> {
                Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                       | WindowInsets.Type.ime() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return insets;
            });
        }
        setContentView(root);
        home();
    }

    private int dp(int size) { return Math.round(size * getResources().getDisplayMetrics().density); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private void pad(View v, int h, int y) { v.setPadding(dp(h), dp(y), dp(h), dp(y)); }
    private LinearLayout.LayoutParams full(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,-2);
        p.topMargin = dp(top);
        return p;
    }
    private LinearLayout.LayoutParams stretch() { return new LinearLayout.LayoutParams(0,-2,1); }
    private TextView label(String value, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextColor(color); t.setTextSize(sp);
        t.setLineSpacing(0, 1.1f);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    private GradientDrawable box(int color, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color); shape.setCornerRadius(dp(radius));
        return shape;
    }
    private Button button(String text, int fg, int bg, View.OnClickListener onClick) {
        Button b = new Button(this);
        b.setText(text); b.setAllCaps(false); b.setTextSize(15);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(dp(48)); b.setMinimumHeight(dp(48));
        b.setTypeface(Typeface.DEFAULT_BOLD); b.setTextColor(fg); b.setStateListAnimator(null);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x28006258),box(bg,14),null));
        b.setOnClickListener(onClick); pad(b,14,9);
        return b;
    }
    private void page(View v) {
        root.removeAllViews();
        root.addView(v, new FrameLayout.LayoutParams(-1,-1));
    }
    private ScrollView scroll(LinearLayout content) {
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.addView(content, new ScrollView.LayoutParams(-1,-2));
        return s;
    }
    private void home() {
        screen = HOME;
        LinearLayout body = column();
        pad(body,22,24);
        LinearLayout head = column();
        pad(head,24,26);
        GradientDrawable gradient = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            new int[]{0xff0a3540,0xff075b55});
        gradient.setCornerRadius(dp(26));
        head.setBackground(gradient);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.wing);
        head.addView(icon,new LinearLayout.LayoutParams(dp(56),dp(56)));
        head.addView(label("岭师选课",32,WHITE,true),full(22));
        head.addView(label("lnuElytra   /   岭南师范学院",14,0xffbce5de,false),full(4));
        body.addView(head,full(0));
        body.addView(label("选择登录方式",20,INK,true),full(26));
        body.addView(entry(true),full(14));
        body.addView(entry(false),full(12));
        body.addView(label("账号和密码在学校网页中填写。选定教学班并确认后，才会提交选课申请。",14,MUTED,false),full(20));
        page(scroll(body));
    }
    private View entry(boolean useVpn) {
        LinearLayout tile = column();
        pad(tile,20,19);
        int bg = useVpn ? TEAL : WHITE, fg = useVpn ? WHITE : INK, sub = useVpn ? 0xffdbf6ef : MUTED;
        tile.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2531938a), box(bg,20),null));
        LinearLayout line = row();
        line.addView(label(useVpn ? "WebVPN 登录" : "教务系统直连",20,fg,true),stretch());
        line.addView(label("→",23,useVpn ? GOLD : TEAL,true));
        tile.addView(line,full(0));
        tile.addView(label(useVpn ? "校外推荐  ·  统一认证或账号登录" : "校园网  ·  正方教务账号密码",14,sub,false),full(4));
        tile.addView(label(useVpn ? "csvpn.lingnan.edu.cn" : "jw.lingnan.edu.cn",13,sub,false),full(7));
        tile.setFocusable(true);
        tile.setOnClickListener(v -> {
            if (useVpn) begin(true);
            else new AlertDialog.Builder(this).setTitle("直连学校教务系统")
                .setMessage("原教务地址使用 HTTP，请只在可信的校园网内使用。校外可改用 WebVPN。")
                .setNegativeButton("取消",null).setPositiveButton("继续直连",(d,w) -> begin(false)).show();
        });
        return tile;
    }

    private boolean canBrowse(Uri u) {
        String h = u.getHost();
        if (h == null || u.getUserInfo() != null) return false;
        h = h.toLowerCase(java.util.Locale.ROOT);
        if ("https".equals(u.getScheme()))
            return (u.getPort() == -1 || u.getPort() == 443) && (h.endsWith(".lingnan.edu.cn") || h.equals("lingnan.edu.cn"));
        return !vpn && "http".equals(u.getScheme()) && "jw.lingnan.edu.cn".equals(h)
                && (u.getPort() == -1 || u.getPort() == 80);
    }
    @SuppressWarnings("SetJavaScriptEnabled")
    private void begin(boolean useVpn) {
        vpn = useVpn;
        screen = LOGIN;
        final int tag = ++generation;
        login = column();
        LinearLayout bar = row(); pad(bar,6,6);
        bar.addView(button("退出",TEAL,BG,v -> leave()));
        host = label(vpn ? "WebVPN" : "教务系统",14,INK,true);
        host.setGravity(Gravity.CENTER);
        host.setEllipsize(TextUtils.TruncateAt.END); host.setSingleLine(true);
        bar.addView(host,stretch());
        bar.addView(button("刷新",TEAL,BG,v -> { if (!busy) web.reload(); }));
        login.addView(bar,full(0));
        loading = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        login.addView(loading,new LinearLayout.LayoutParams(-1,dp(3)));
        try {
            web = new WebView(this);
            jar = CookieManager.getInstance();
        } catch (RuntimeException e) {
            endSession();
            new AlertDialog.Builder(this).setMessage("无法加载登录页面，请启用或更新 Android 系统 WebView。")
                    .setPositiveButton("知道了",null).show();
            return;
        }
        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setSupportMultipleWindows(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setBuiltInZoomControls(true); settings.setDisplayZoomControls(false);
        web.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        jar.setAcceptCookie(true);
        jar.setAcceptThirdPartyCookies(web,false);
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int progress) {
                if (view != web) return;
                loading.setProgress(progress);
                loading.setVisibility(progress == 100 ? View.INVISIBLE : View.VISIBLE);
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
                if (canBrowse(request.getUrl())) return false;
                hint.setText("此链接不在学校登录域名内，请返回学校门户。");
                return true;
            }
            @Override public void onPageStarted(WebView view, String url, Bitmap icon) {
                if (view != web) return;
                Uri u = Uri.parse(url);
                if (!canBrowse(u)) { view.stopLoading(); return; }
                host.setText(u.getHost());
                if (!busy) hint.setText(instruction());
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest req, WebResourceError err) {
                if (v == web && req.isForMainFrame())
                    hint.setText(vpn ? "门户连接失败，请检查网络后刷新。" : "直连失败。校外请退出并选择 WebVPN 登录。");
            }
        });
        login.addView(web, new LinearLayout.LayoutParams(-1,0,1));
        hint = label(instruction(),13,MUTED,false);
        pad(hint,16,8);
        login.addView(hint,full(0));
        LinearLayout foot = row(); pad(foot,12,9);
        openOffice = button("打开教务",TEAL,PALE,v -> web.loadUrl(Routes.GATEWAY + Routes.SSO));
        if (vpn) {
            foot.addView(openOffice, stretch());
            foot.addView(new Space(this),new LinearLayout.LayoutParams(dp(10),1));
        }
        enter = button("已登录，进入选课",WHITE,TEAL,v -> connect());
        foot.addView(enter,new LinearLayout.LayoutParams(0,-2,1.55f));
        login.addView(foot,full(0));
        page(login);
        enter.setEnabled(false);
        openOffice.setEnabled(false);
        WebStorage.getInstance().deleteAllData();
        jar.removeAllCookies(removed -> {
            if (tag != generation || web == null) return;
            web.loadUrl(vpn ? Routes.PORTAL : Routes.DIRECT + Routes.LOGIN);
            enter.setEnabled(true);
            openOffice.setEnabled(true);
        });
    }
    private String instruction() {
        return vpn ? "在学校页面完成认证后点“进入选课”。如需二次登录，请先点“打开教务”。"
                   : "请用正方教务账号和密码登录，再点“进入选课”。";
    }

    private void connect() {
        if (busy || web == null || web.getUrl() == null) return;
        Uri u = Uri.parse(web.getUrl());
        String expected = vpn ? "csvpn.lingnan.edu.cn" : "jw.lingnan.edu.cn";
        if (!canBrowse(u) || !expected.equalsIgnoreCase(u.getHost())
                || (vpn && "/login".equals(u.getPath()))) {
            hint.setText("请先完成学校认证并等待页面跳转。");
            return;
        }
        try {
            if (http != null) http.close();
            http = new SchoolHttp(vpn, "https".equals(u.getScheme()), new SchoolHttp.Cookies() {
                public String get(String url) { return jar.getCookie(url); }
                public void put(String url, String header) { jar.setCookie(url,header); }
            }, web.getSettings().getUserAgentString());
            client = new CourseClient(http,vpn);
            hint.setText("正在核对教务登录状态…");
            run(client::connect, this::showCourses, false);
        } catch (Exception e) {
            hint.setText("无法连接教务系统，请刷新后重试。");
        }
    }

    private interface Success<T> { void accept(T value); }
    private <T> void run(Callable<T> job, Success<T> done, boolean submitting) {
        if (busy) return;
        final int tag = generation;
        setBusy(true);
        worker.execute(() -> {
            try {
                T result = job.call();
                runOnUiThread(() -> {
                    if (tag != generation) return;
                    setBusy(false);
                    done.accept(result);
                });
            } catch (Exception failure) {
                runOnUiThread(() -> {
                    if (tag != generation) return;
                    setBusy(false);
                    if (failure instanceof CourseClient.Notice && ((CourseClient.Notice)failure).expired) {
                        if (screen == COURSES) returnToWeb();
                        hint.setText(submitting ? "会话已失效。请在教务页面核对已选课程后再继续。" : failure.getMessage());
                        return;
                    }
                    String msg;
                    if (submitting) msg = "没有收到明确的提交结果。请先到教务页面核对已选课程，避免重复提交。";
                    else if (failure instanceof CourseClient.Notice) msg = failure.getMessage();
                    else if (failure instanceof java.io.IOException)
                        msg = vpn ? "WebVPN 连接失败。请检查网络，或先在门户中打开教务系统。" : "无法连接教务系统，请检查校园网或改用 WebVPN。";
                    else msg = "未识别到教务数据，请回到学校页面核对登录状态和选课批次。";
                    if (screen == LOGIN) hint.setText(msg);
                    else { message.setTextColor(WARN); message.setText(msg); }
                });
            }
        });
    }
    private void setBusy(boolean value) {
        busy = value;
        if (screen == LOGIN) {
            enter.setEnabled(!busy); openOffice.setEnabled(!busy);
            enter.setAlpha(busy ? 0.55f : 1f);
        } else if (screen == COURSES) {
            submitSearch.setEnabled(!busy);
            submitSearch.setAlpha(busy ? 0.55f : 1f);
            query.setEnabled(!busy);
        }
    }
    private void showCourses(String user) {
        screen = COURSES;
        web.onPause();
        LinearLayout container = column();
        LinearLayout top = row(); pad(top,8,8);
        top.addView(button("教务页面",TEAL,BG,v -> { if (!busy) returnToWeb(); }));
        String suffix = user.length() > 4 ? user.substring(user.length()-4) : "";
        TextView account = label((vpn ? "WebVPN" : "教务直连") + "  ·  ****" + suffix,13,MUTED,false);
        account.setGravity(Gravity.CENTER);
        top.addView(account,stretch());
        top.addView(button("退出",TEAL,BG,v -> leave()));
        container.addView(top,full(0));
        LinearLayout content = column();
        pad(content,18,12);
        content.addView(label("查询教学班",26,INK,true),full(0));
        content.addView(label("输入课程号或完整教学班，例如 (2025-2026-2)-77101504-02",14,MUTED,false),full(7));
        LinearLayout searchBox = row();
        query = new EditText(this);
        query.setSingleLine(); query.setTextSize(16); query.setTextColor(INK);
        query.setHint("课程号 / 教学班"); query.setHintTextColor(MUTED);
        query.setBackground(box(WHITE,14)); pad(query,13,12);
        query.setMinimumHeight(dp(50));
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        query.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        query.setOnEditorActionListener((v,a,e) -> {
            if (a == EditorInfo.IME_ACTION_SEARCH) { search(); return true; }
            return false;
        });
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int a,int b,int c) {}
            public void onTextChanged(CharSequence s,int a,int b,int c) {}
            public void afterTextChanged(Editable e) {
                if (results != null) results.removeAllViews();
                if (message != null) message.setText("");
            }
        });
        searchBox.addView(query,stretch());
        searchBox.addView(new Space(this),new LinearLayout.LayoutParams(dp(9),1));
        submitSearch = button("查询",WHITE,TEAL,v -> search());
        searchBox.addView(submitSearch);
        content.addView(searchBox,full(18));
        message = label("查询不会提交选课。请核对教学班，再确认提交。",14,MUTED,false);
        content.addView(message,full(16));
        results = column();
        content.addView(results,full(4));
        container.addView(scroll(content),new LinearLayout.LayoutParams(-1,0,1));
        page(container);
    }
    private void search() {
        if (busy || screen != COURSES) return;
        String q = query.getText().toString().trim();
        if (q.isEmpty()) { query.setError("请输入课程号或教学班"); return; }
        ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(query.getWindowToken(),0);
        message.setTextColor(MUTED);
        message.setText("正在获取选课批次和教学班…");
        results.removeAllViews();
        CourseClient active = client;
        run(() -> active.search(q), this::render, false);
    }
    private void render(List<CourseClient.Section> rows) {
        message.setTextColor(TEAL);
        message.setText("找到 " + rows.size() + " 个教学班，请核对教师和时间。");
        for (CourseClient.Section section : rows) {
            LinearLayout card = column();
            card.setBackground(box(WHITE,18)); pad(card,18,17);
            card.addView(label(section.name.isEmpty() ? section.course : section.name,19,INK,true),full(0));
            card.addView(label("课程号  " + section.course + "\n教学班  " + section.number,13,MUTED,false),full(7));
            card.addView(label("教师  " + section.teacher,15,INK,false),full(14));
            card.addView(label("时间  " + section.time,15,INK,false),full(6));
            if (!section.room.isEmpty()) card.addView(label("地点  " + section.room,15,INK,false),full(6));
            card.addView(button("选择这个教学班",TEAL,PALE,v -> confirm(section)),full(15));
            results.addView(card,full(12));
        }
    }
    private void confirm(CourseClient.Section row) {
        if (busy || screen != COURSES) return;
        String details = (row.name.isEmpty() ? "" : row.name+"\n") + "课程号  " + row.course
              + "\n教学班  " + row.number + "\n教师  " + row.teacher + "\n时间  " + row.time
              + (row.room.isEmpty() ? "" : "\n地点  "+row.room) + "\n\n确认向学校提交这一次选课申请吗？";
        new AlertDialog.Builder(this).setTitle("核对选课信息").setMessage(details)
            .setNegativeButton("取消",null).setPositiveButton("确认提交",(d,w) -> {
                if (busy || screen != COURSES) return;
                results.removeAllViews();
                message.setText("正在提交，请等待教务系统回复…");
                CourseClient active = client;
                run(() -> active.submit(row), result -> {
                    message.setTextColor(result.startsWith("选课成功") ? TEAL : WARN);
                    message.setText(result);
                    new AlertDialog.Builder(this).setTitle("选课结果").setMessage(result)
                        .setPositiveButton("知道了",null).show();
                }, true);
            }).show();
    }
    private void returnToWeb() {
        screen = LOGIN;
        page(login);
        web.onResume();
        hint.setText(instruction());
        message = null; results = null; query = null;
    }
    private void leave() {
        if (busy) { Toast.makeText(this,"请等待本次请求结束",Toast.LENGTH_SHORT).show(); return; }
        new AlertDialog.Builder(this).setTitle("退出当前账号？").setMessage("清除本应用的登录会话并返回首页。")
            .setNegativeButton("取消",null).setPositiveButton("退出",(d,w) -> endSession()).show();
    }
    private void release() {
        ++generation;
        if (http != null) { http.close(); http = null; }
        client = null;
        if (web != null) {
            web.stopLoading(); web.clearHistory(); web.clearCache(true);
            if (web.getParent() != null) ((ViewGroup)web.getParent()).removeView(web);
            web.destroy();
            web = null;
            if (jar != null) jar.removeAllCookies(null);
            WebStorage.getInstance().deleteAllData();
        }
        login = null; message = null; results = null; query = null;
    }
    private void endSession() { release(); home(); }
    @Override public void onBackPressed() {
        if (busy) { leave(); return; }
        if (screen == COURSES) returnToWeb();
        else if (screen == LOGIN && web != null && web.canGoBack()) web.goBack();
        else if (screen == LOGIN) leave();
        else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        release();
        worker.shutdownNow();
        super.onDestroy();
    }
}
