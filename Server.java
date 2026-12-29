import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** DebateHub: zero-dependency Java web app. Run: java Server.java */
public class Server {
    static HashMap<String, ArrayList<HashMap<String, Object>>> db = new HashMap<>();
    static final Map<String, Object> sessions = new HashMap<>();
    static final Path FILE = Path.of("debatehub.db");
    static final Path UPLOAD_DIR = Path.of("uploads");
    static final long MAX_UPLOAD = 10L * 1024 * 1024;

    public static void main(String[] args) throws Exception {
        load();
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        HttpServer s = HttpServer.create(new InetSocketAddress(port), 0);
        s.createContext("/", Server::handle);
        s.start();
        System.out.println("DebateHub running at http://localhost:" + port);
    }

    static synchronized void handle(HttpExchange x) throws IOException {
        try {
            String path = x.getRequestURI().getPath();
            if (path.startsWith("/uploads/")) {
                String name = path.substring("/uploads/".length());
                check(name.matches("[a-f0-9]{32}\\.(pdf|doc|docx)"), "Invalid file");
                Path file = UPLOAD_DIR.resolve(name).normalize();
                check(file.startsWith(UPLOAD_DIR) && Files.isRegularFile(file), "File not found");
                String type = name.endsWith(".pdf") ? "application/pdf" :
                    name.endsWith(".doc") ? "application/msword" :
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
                x.getResponseHeaders().set("Content-Disposition", "inline; filename=\"" + name + "\"");
                send(x, 200, type, Files.readAllBytes(file));
                return;
            }
            if (!path.startsWith("/api/")) {
                send(x, 200, "text/html", Files.readAllBytes(Path.of("web/index.html")));
                return;
            }
            String token = x.getRequestHeaders().getFirst("X-Token");
            var me = token == null ? null : find("users", sessions.get(token));
            String action = path.substring(5);
            if (action.equals("upload")) {
                var out = upload(x, me);
                save();
                send(x, 200, "application/json", json(out).getBytes(StandardCharsets.UTF_8));
                return;
            }
            Map<String, String> p = new HashMap<>();
            for (String kv : new String(x.getRequestBody().readNBytes(20000), StandardCharsets.UTF_8).split("&")) {
                String[] a = kv.split("=", 2);
                if (a.length == 2) p.put(a[0], URLDecoder.decode(a[1], "UTF-8").trim());
            }
            Object out = action.equals("state") ? state(me) : act(action, p, me, token);
            if (!action.equals("state")) save();
            send(x, 200, "application/json", json(out).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            String msg = e instanceof IllegalArgumentException ? e.getMessage() : "Request failed";
            send(x, 400, "application/json", json(Map.of("error", msg)).getBytes(StandardCharsets.UTF_8));
        }
    }

    static Object upload(HttpExchange x, HashMap<String, Object> me) throws Exception {
        check(me != null && "admin".equals(me.get("role")), "Admins only");
        String ct = x.getRequestHeaders().getFirst("Content-Type");
        check(ct != null && ct.toLowerCase().startsWith("multipart/form-data;") && ct.contains("boundary="),
                "Expected a multipart file upload");
        String boundary = "--" + ct.substring(ct.indexOf("boundary=") + 9).trim().replace("\"", "");
        byte[] body = x.getRequestBody().readNBytes((int) MAX_UPLOAD + 65536);
        check(body.length <= MAX_UPLOAD + 65536, "Upload is too large (10 MB maximum)");
        String raw = new String(body, StandardCharsets.ISO_8859_1);
        int headerEnd = raw.indexOf("\r\n\r\n");
        check(headerEnd >= 0, "Invalid upload request");
        String headers = raw.substring(0, headerEnd);
        int start = headerEnd + 4, end = raw.indexOf("\r\n" + boundary, start);
        check(end > start, "No file was supplied");
        String disposition = headers;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("filename=\\\"([^\\\"]*)\\\"", java.util.regex.Pattern.CASE_INSENSITIVE).matcher(disposition);
        check(m.find(), "No file was supplied");
        String original = Paths.get(m.group(1).replace('\\', '/')).getFileName().toString();
        String lower = original.toLowerCase(Locale.ROOT);
        check(lower.endsWith(".pdf") || lower.endsWith(".doc") || lower.endsWith(".docx"),
                "Only PDF, DOC and DOCX files are allowed");
        String title = original.length() > 120 ? original.substring(0, 120) : original;
        byte[] data = Arrays.copyOfRange(body, start, end);
        check(data.length > 0 && data.length <= MAX_UPLOAD, "File must be between 1 byte and 10 MB");
        Files.createDirectories(UPLOAD_DIR);
        String ext = lower.substring(lower.lastIndexOf('.'));
        String stored = UUID.randomUUID().toString().replace("-", "") + ext;
        Files.write(UPLOAD_DIR.resolve(stored), data, StandardOpenOption.CREATE_NEW);
        var doc = add("documents", "title", title, "file", stored, "type", ext.substring(1),
                "size", data.length, "by", me.get("id"), "date", LocalDate.now().toString());
        return Map.of("ok", true, "document", doc);
    }

    static Object act(String a, Map<String, String> p, HashMap<String, Object> me, String token) throws Exception {
        if (a.equals("register")) {
            String name = need(p, "name"), pw = need(p, "password");
            check(pw.length() >= 6, "Password needs 6+ characters");
            check(table("users").stream().noneMatch(u -> name.equalsIgnoreCase((String) u.get("name"))), "Username taken");
            String salt = random();
            String role = table("users").isEmpty() ? "admin" : "teacher".equals(p.get("role")) ? "teacher" : "student".equals(p.get("role")) ? "student" : "member";
            var u = add("users", "name", name, "salt", salt, "hash", hash(pw, salt), "role", role, "streak", 0, "last", "");
            return login(u);
        }
        if (a.equals("login")) {
            for (var u : table("users"))
                if (u.get("name").toString().equalsIgnoreCase(need(p, "name"))
                        && u.get("hash").equals(hash(need(p, "password"), (String) u.get("salt")))) return login(u);
            throw new IllegalArgumentException("Wrong username or password");
        }
        check(me != null, "Please log in first");
        Object uid = me.get("id");
        boolean admin = me.get("role").equals("admin");
        switch (a) {
            case "logout" -> sessions.remove(token);
            case "topic" -> add("topics", "title", need(p, "title"), "cat", need(p, "cat"), "by", uid);
            case "argument" -> {
                check(find("topics", num(p, "topic")) != null, "Topic not found");
                add("args", "topic", num(p, "topic"), "side", "Against".equals(p.get("side")) ? "Against" : "For",
                        "text", need(p, "text"), "by", uid);
            }
            case "comment" -> {
                int argId = num(p, "arg");
                check(find("args", argId) != null, "Argument not found");
                add("comments", "arg", argId, "text", need(p, "text"), "by", uid);
            }
            case "vote" -> {   // one argument vote per user, click again to undo
                var arg = find("args", num(p, "arg"));
                check(arg != null && !arg.get("by").equals(uid), "You cannot vote for your own argument");
                if (!table("votes").removeIf(v -> v.get("by").equals(uid) && v.get("arg").equals(arg.get("id"))))
                    add("votes", "arg", arg.get("id"), "by", uid);
            }
            case "poll" -> {
                int t = num(p, "topic");
                table("polls").removeIf(v -> v.get("by").equals(uid) && v.get("topic").equals(t));
                add("polls", "topic", t, "side", "Against".equals(p.get("side")) ? "Against" : "For", "by", uid);
            }
            case "feedback" -> add("feedback", "text", need(p, "text"), "stars", Math.max(1, Math.min(5, num(p, "stars"))), "by", uid);
            case "report" -> {
                int argId = num(p, "arg");
                check(find("args", argId) != null, "Argument not found");
                add("reports", "arg", argId, "by", uid);
            }
            case "delete" -> {
                check(admin, "Admins only");
                String t = need(p, "table");
                check(t.equals("topics") || t.equals("args") || t.equals("reports"), "Not allowed");
                int id = num(p, "id");
                table(t).removeIf(r -> r.get("id").equals(id));
                table("args").removeIf(r -> find("topics", r.get("topic")) == null);
                table("reports").removeIf(r -> find("args", r.get("arg")) == null);
                table("comments").removeIf(r -> find("args", r.get("arg")) == null);
                table("votes").removeIf(r -> find("args", r.get("arg")) == null);
            }
            default -> throw new IllegalArgumentException("Unknown action");
        }
        return Map.of("ok", true);
    }

    static Object login(HashMap<String, Object> u) {
        String today = LocalDate.now().toString(), last = (String) u.get("last");
        if (!today.equals(last)) {
            u.put("streak", last.equals(LocalDate.now().minusDays(1).toString()) ? (int) u.get("streak") + 1 : 1);
            u.put("last", today);
        }
        String t = random();
        sessions.put(t, u.get("id"));
        return Map.of("token", t);
    }

    static Object state(HashMap<String, Object> me) {
        var out = new HashMap<String, Object>();
        for (String t : List.of("topics", "args", "comments", "votes", "polls", "documents")) out.put(t, table(t));
        var users = new ArrayList<Map<String, Object>>();
        for (var u : table("users"))
            users.add(Map.of("id", u.get("id"), "name", u.get("name"), "role", u.get("role"), "streak", u.get("streak")));
        out.put("users", users);
        out.put("me", me == null ? 0 : me.get("id"));
        if (me != null && me.get("role").equals("admin")) {
            out.put("feedback", table("feedback"));
            out.put("reports", table("reports"));
        }
        return out;
    }

    static ArrayList<HashMap<String, Object>> table(String n) { return db.computeIfAbsent(n, k -> new ArrayList<>()); }

    static HashMap<String, Object> find(String t, Object id) {
        return table(t).stream().filter(r -> r.get("id").equals(id)).findFirst().orElse(null);
    }

    static HashMap<String, Object> add(String t, Object... kv) {
        var r = new HashMap<String, Object>();
        r.put("id", table(t).stream().mapToInt(o -> (int) o.get("id")).max().orElse(0) + 1);
        for (int i = 0; i < kv.length; i += 2) r.put((String) kv[i], kv[i + 1]);
        table(t).add(r);
        return r;
    }

    static void check(boolean ok, String msg) { if (!ok) throw new IllegalArgumentException(msg); }
    static String need(Map<String, String> p, String k) {
        String v = p.getOrDefault(k, "");
        check(!v.isEmpty() && v.length() <= 1500, "Please fill in " + k + " (max 1500 characters)");
        return v;
    }
    static int num(Map<String, String> p, String k) { return Integer.parseInt(need(p, k)); }
    static String random() {
        byte[] b = new byte[18];
        new SecureRandom().nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
    }
    static String hash(String pw, String salt) throws Exception {
        var spec = new PBEKeySpec(pw.toCharArray(), salt.getBytes(), 120000, 256);
        return Base64.getEncoder().encodeToString(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded());
    }

    static String json(Object o) {
        if (o instanceof Map<?, ?> m) {
            var j = new StringJoiner(",", "{", "}");
            m.forEach((k, v) -> j.add(json(k.toString()) + ":" + json(v)));
            return j.toString();
        }
        if (o instanceof List<?> l) {
            var j = new StringJoiner(",", "[", "]");
            l.forEach(v -> j.add(json(v)));
            return j.toString();
        }
        if (o instanceof Number || o instanceof Boolean) return o.toString();
        var b = new StringBuilder("\"");
        for (char c : String.valueOf(o).toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c < 32) b.append(String.format("\\u%04x", (int) c));
            else b.append(c);
        }
        return b.append('"').toString();
    }

    static void send(HttpExchange x, int code, String type, byte[] body) throws IOException {
        x.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        x.sendResponseHeaders(code, body.length);
        try (var os = x.getResponseBody()) { os.write(body); }
    }

    static void save() throws IOException {
        try (var o = new ObjectOutputStream(Files.newOutputStream(FILE))) { o.writeObject(db); }
    }

    @SuppressWarnings("unchecked")
    static void load() throws Exception {
        if (Files.exists(FILE)) {
            try (var i = new ObjectInputStream(Files.newInputStream(FILE))) { db = (HashMap<String, ArrayList<HashMap<String, Object>>>) i.readObject(); }
            return;
        }
        String seed = """
            Technology:Will AI create more jobs than it destroys?|Should social media require age verification?
            Cyber Security:Should companies ever pay ransomware demands?|Should governments be able to bypass encryption?
            Education:Should exams be replaced by projects?|Should attendance be compulsory in college?
            Politics:Should voting be compulsory?|Should the voting age be lowered to 16?
            Ethics:Is it ethical to test medicines on animals?|Should self-driving cars protect passengers first?
            Environment:Should single-use plastic be banned?|Is nuclear power key to clean energy?
            Health:Should junk food be taxed?|Should schools start later in the morning?
            Economy:Is a four-day work week practical?|Should public transport be free?
            Sports:Are esports real sports?|Should technology replace referees?
            Society:Is remote work better than office work?|Do celebrities have a duty to be role models?""";
        for (String line : seed.split("\n")) {
            String[] a = line.strip().split(":", 2);
            for (String title : a[1].split("\\|")) add("topics", "title", title, "cat", a[0], "by", 0);
        }
    }
}
