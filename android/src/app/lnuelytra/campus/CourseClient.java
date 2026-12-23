package app.lnuelytra.campus;

import org.json.JSONArray;
import org.json.JSONObject;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import java.io.IOException;
import java.util.*;

/** Android binding for the forms in src/method/{init,fetch_course,select_course}.rs. */
final class CourseClient {
    interface Transport {
        String request(String path, Map<String,String> form) throws IOException;
    }
    static final class Notice extends IOException {
        final boolean expired;
        Notice(String message) { this(message, false); }
        Notice(String message, boolean expired) { super(message); this.expired = expired; }
    }
    static final class Section {
        final String course, name, teacher, time, number, room;
        private final String executionId;
        Section(String course, String name, JSONObject row) {
            this.course = course;
            this.name = name;
            teacher = text(row, "jsxx");
            time = text(row, "sksj");
            room = text(row, "jxdd");
            String label = text(row, "jxbmc");
            number = label.isEmpty() ? text(row, "jxb_id") : label;
            executionId = text(row, "do_jxb_id");
        }
    }
    private static String text(JSONObject obj, String key) {
        return obj.isNull(key) ? "" : obj.optString(key, "").trim();
    }
    private final Transport http;
    private final boolean vpn;
    private final Map<String,String> params = new HashMap<>();
    private final List<Section> available = new ArrayList<>();
    private String account;

    CourseClient(Transport http, boolean vpn) {
        this.http = http;
        this.vpn = vpn;
    }
    static Notice expired() {
        return new Notice("请先完成学校登录。如已登录，请在门户打开教务系统，再点进入选课。", true);
    }
    private String check(String path) throws IOException {
        Document page = Jsoup.parse(http.request(path, null));
        Element key = page.getElementById("sessionUserKey");
        String value = key == null ? "" : key.attr("value").trim();
        if (value.isEmpty()) throw expired();
        return value;
    }
    String connect() throws IOException {
        available.clear();
        params.clear();
        account = null;
        if (vpn) {
            try { account = check(Routes.SSO); }
            catch (Notice failure) { if (!failure.expired) throw failure; }
        }
        if (account == null) account = check(Routes.LOGIN);
        return account;
    }
    private String data(String path, Map<String,String> form) throws IOException {
        String content = http.request(path, form).trim();
        if (content.startsWith("<")) {
            Document page = Jsoup.parse(content);
            if (page.selectFirst("#cas-login, #second_login_form, input[name=auth_type], input[name=yhm], input[name=mm], #session_error") != null)
                throw expired();
        }
        return content;
    }
    private void hidden(String content) {
        for (Element el : Jsoup.parse(content).select("input[type=hidden][name]")) {
            params.put(el.attr("name"), el.attr("value"));
        }
    }
    private void init() throws IOException {
        params.clear();
        hidden(data(Routes.INDEX, null));
        String batch = param("firstXkkzId");
        if (batch.isEmpty()) throw new Notice("未找到当前选课批次，请在教务页面核对开放时间。");
        Map<String,String> display = new LinkedHashMap<>();
        display.put("xkkz_id", batch);
        display.put("xszxzt", "1");
        display.put("kspage", "1");
        hidden(data(Routes.DISPLAY, display));
    }
    private String param(String key) { return params.getOrDefault(key, ""); }

    List<Section> search(String q) throws Exception {
        available.clear();
        if (account == null) throw expired();
        q = q.trim();
        if (q.isEmpty()) throw new Notice("请输入课程号或完整教学班。");
        init();
        Map<String,String> common = new LinkedHashMap<>();
        common.put("filter_list[0]", q);
        for (String key : new String[]{"xbm","ccdm","xkxnm","xkxqm","xsbj","mzm","xz","bh_id","xqh_id","zyfx_id","xslbdm"})
            common.put(key, param(key));
        common.put("kklxdm", param("firstKklxdm"));
        common.put("jg_id", param("jg_id_1"));
        Map<String,String> filter = new LinkedHashMap<>(common);
        filter.put("kspage", "1");
        filter.put("jspage", "10");
        JSONArray matches = new JSONObject(data(Routes.SEARCH, filter)).getJSONArray("tmpList");
        if (matches.length() == 0) throw new Notice("没有匹配课程，请核对课程号或教学班。");
        JSONObject first = matches.getJSONObject(0);
        String course = text(first, "kch_id");
        if (course.isEmpty()) throw new Notice("教务系统未提供课程号，请换用完整教学班查询。");
        for (int i = 1; i < matches.length(); i++) {
            if (!course.equals(text(matches.getJSONObject(i), "kch_id")))
                throw new Notice("匹配了多门课程，请输入更精确的课程号或完整教学班。");
        }
        common.put("kch_id", course);
        common.put("xkkz_id", param("firstXkkzId"));
        common.put("bklx_id", param("bklx_id"));
        common.put("njdm_id", param("njdm_id"));
        JSONArray rows = new JSONArray(data(Routes.CLASSES, common));
        for (int i = 0; i < rows.length(); i++) {
            Section row = new Section(course, text(first, "kcmc"), rows.getJSONObject(i));
            if (!row.executionId.isEmpty()) available.add(row);
        }
        if (available.isEmpty()) throw new Notice("该课程暂无可选教学班。");
        return new ArrayList<>(available);
    }
    String submit(Section section) throws Exception {
        if (account == null || !available.contains(section)) throw new Notice("请重新查询并选择教学班。");
        // Consume the search before sending anything. Never retry an ambiguous POST.
        available.clear();
        if (!account.equals(check(Routes.LOGIN))) throw expired();
        Map<String,String> form = new LinkedHashMap<>();
        form.put("jxb_ids", section.executionId);
        form.put("kch_id", section.course);
        form.put("qz", "0");
        form.put("njdm_id", param("njdm_id"));
        form.put("zyh_id", param("zyh_id"));
        JSONObject result = new JSONObject(data(Routes.SELECT, form));
        String msg = text(result, "msg");
        if ("1".equals(result.getString("flag")))
            return "选课成功。请在已选课程中核对结果。" + msg;
        return "选课未成功。" + (msg.isEmpty() ? "请在教务页面查看详情。" : msg);
    }
}
