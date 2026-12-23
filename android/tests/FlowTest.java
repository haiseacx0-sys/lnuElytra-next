package app.lnuelytra.campus;

import java.io.IOException;
import java.net.URL;
import java.util.*;

public final class FlowTest {
    private static int checks;
    static void expect(boolean condition) {
        if (!condition) throw new AssertionError("Failed assertion " + (checks+1));
        checks++;
    }
    interface Operation { void run() throws Exception; }
    static void reject(Operation operation, boolean expired) throws Exception {
        try { operation.run(); throw new AssertionError("Unexpected operation success"); }
        catch (CourseClient.Notice e) { expect(e.expired == expired); }
    }
    static final class Mock implements CourseClient.Transport {
        final List<String> paths = new ArrayList<>();
        boolean fallback, closed, expired, multiple, lost;
        int submissions;
        String user = "12345678";
        public String request(String path, Map<String,String> f) throws IOException {
            paths.add(path);
            if (path.equals(Routes.SSO) && fallback) return "<html>SSO</html>";
            if (path.equals(Routes.SSO) || path.equals(Routes.LOGIN)) {
                expect(f == null);
                return "<input id='sessionUserKey' value='" + user + "'>";
            }
            if (path.equals(Routes.INDEX)) {
                expect(f == null);
                return closed ? "<body>closed</body>" :
                        "<input type='hidden' name='firstXkkzId' value='B1'><input type='hidden' name='firstKklxdm' value='10'>";
            }
            if (path.equals(Routes.DISPLAY)) {
                expect("B1".equals(f.get("xkkz_id")) && "1".equals(f.get("kspage")));
                return "<input type='hidden' name='njdm_id' value='2026'><input type='hidden' name='zyh_id' value='major'>"
                    + "<input type='hidden' name='jg_id_1' value='school'>";
            }
            if (path.equals(Routes.SEARCH)) {
                expect("77101504".equals(f.get("filter_list[0]")));
                expect("school".equals(f.get("jg_id")) && "10".equals(f.get("kklxdm")));
                if (expired) return "<form id='form'><input name='auth_type'></form>";
                if (multiple) return "{\"tmpList\":[{\"kch_id\":\"x\"},{\"kch_id\":\"y\"}]}";
                return "{\"tmpList\":[{\"kch_id\":\"77101504\",\"kcmc\":\"选修课\"}]}";
            }
            if (path.equals(Routes.CLASSES)) {
                expect("B1".equals(f.get("xkkz_id")) && "77101504".equals(f.get("kch_id")));
                return "[{\"do_jxb_id\":\"one\",\"jxb_id\":\"1\",\"jsxx\":\"老师甲\",\"sksj\":\"周一\"},"
                    + "{\"do_jxb_id\":\"two\",\"jxb_id\":\"2\",\"jsxx\":\"老师乙\",\"sksj\":\"周二\"}]";
            }
            if (path.equals(Routes.SELECT)) {
                submissions++;
                expect("two".equals(f.get("jxb_ids")) && "77101504".equals(f.get("kch_id")));
                expect("2026".equals(f.get("njdm_id")) && "major".equals(f.get("zyh_id")) && "0".equals(f.get("qz")));
                if (lost) throw new IOException("Connection lost");
                return "{\"flag\":\"1\",\"msg\":null}";
            }
            throw new AssertionError("Unknown route");
        }
    }
    private static void flow(boolean vpn, boolean fallback) throws Exception {
        Mock mock = new Mock();
        mock.fallback = fallback;
        CourseClient c = new CourseClient(mock,vpn);
        reject(() -> c.search("77101504"), true);
        expect("12345678".equals(c.connect()));
        expect(mock.paths.get(0).equals(vpn ? Routes.SSO : Routes.LOGIN));
        if (fallback) expect(mock.paths.get(1).equals(Routes.LOGIN));
        List<CourseClient.Section> result = c.search("77101504");
        expect(result.size()==2 && "老师乙".equals(result.get(1).teacher));
        expect(mock.submissions==0);
        expect(c.submit(result.get(1)).startsWith("选课成功"));
        reject(() -> c.submit(result.get(1)),false);
        expect(mock.submissions==1);
        System.out.println("PASS: " + (vpn ? (fallback ? "WebVPN existing session" : "WebVPN SSO") : "direct login")
            + " -> course search -> second class -> duplicate blocked");
    }
    public static void main(String[] args) throws Exception {
        flow(false,false);
        flow(true,false);
        flow(true,true);
        Mock mock = new Mock();
        CourseClient c = new CourseClient(mock,true);
        c.connect();
        mock.closed = true;
        reject(() -> c.search("77101504"),false);
        mock.closed = false; mock.expired = true;
        reject(() -> c.search("77101504"),true);
        mock.expired = false; mock.multiple = true;
        reject(() -> c.search("77101504"),false);
        mock.multiple = false;
        CourseClient.Section selected = c.search("77101504").get(1);
        mock.user = "other-account";
        reject(() -> c.submit(selected), true);
        expect(mock.submissions==0);
        mock.user = "12345678";
        mock.lost = true;
        CourseClient.Section uncertain = c.search("77101504").get(1);
        try { c.submit(uncertain); throw new AssertionError(); } catch (IOException expected) {}
        reject(() -> c.submit(uncertain),false);
        expect(mock.submissions==1);
        System.out.println("PASS: closed, expired, ambiguous, account changed, lost response");
        SchoolHttp vpn = new SchoolHttp(true,false,null,"test");
        SchoolHttp direct = new SchoolHttp(false,false,null,"test");
        expect(vpn.allowed(new URL(Routes.GATEWAY + Routes.SSO)));
        expect(!vpn.allowed(new URL(Routes.DIRECT + Routes.LOGIN)));
        expect(!vpn.allowed(new URL("http://csvpn.lingnan.edu.cn/")));
        expect(!vpn.allowed(new URL("https://csvpn.lingnan.edu.cn.invalid/")));
        expect(!vpn.allowed(new URL("https://example.org@csvpn.lingnan.edu.cn/")));
        expect(direct.allowed(new URL(Routes.DIRECT+Routes.LOGIN)));
        expect(!direct.allowed(new URL(Routes.GATEWAY)));
        expect("filter_list%5B0%5D=A%26B+%2B".equals(SchoolHttp.encode(Collections.singletonMap("filter_list[0]","A&B +"))));
        System.out.println("PASS: origin restrictions and form encoding, "+checks+" assertions in total");
    }
}
