import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class YogaWellnessServer {
    private static final int PORT = 8080;
    private static final Map<String, String> sessions = new HashMap<>(); // sessionId -> username
    private static final String USERNAME = "ajay";
    private static final String PASSWORD = "ajay123";

    private static final String STYLE =
        "<style>"
        + "body { font-family: Arial, sans-serif; margin:0; padding:0; background:#f9f9f9; color:#333; }"
        + "header { background:#00897B; color:white; padding:15px; text-align:center; }"
        + "nav a { margin:0 15px; color:white; text-decoration:none; font-weight:bold; }"
        + "nav a:hover { text-decoration:underline; }"
        + ".hero { text-align:center; padding:60px 20px; background:#e0f2f1; }"
        + "main { padding:20px; text-align:center; }"
        + "ul { list-style:none; padding:0; }"
        + "ul li { background:#d1f2eb; margin:8px 0; padding:12px; border-radius:5px; }"
        + "footer { text-align:center; padding:10px; background:#004D40; color:white; position:fixed; bottom:0; width:100%; }"
        + "form { max-width:300px; margin:20px auto; padding:20px; background:#e0f2f1; border-radius:10px; }"
        + "input { display:block; width:100%; padding:10px; margin:10px 0; }"
        + "button { padding:10px 20px; background:#00897B; color:white; border:none; cursor:pointer; }"
        + ".cta-button { display: inline-block; padding: 12px 25px; margin-top: 20px; background: #00897B; color: white; text-decoration: none; border-radius: 5px; }"
        + ".cta-button:hover { background: #00695C; }"
        // --- NEW STYLES FOR CONTACT PAGE ---
        + ".contact-container { display: flex; flex-wrap: wrap; gap: 20px; justify-content: center; }"
        + ".contact-card { background: #e0f2f1; padding: 25px; border-radius: 10px; flex: 1; min-width: 300px; max-width: 400px; text-align: left; box-shadow: 0 2px 5px rgba(0,0,0,0.1); }"
        + ".contact-card h3 { color: #004D40; margin-top: 0; border-bottom: 2px solid #00897B; padding-bottom: 10px; }"
        + ".contact-card p { line-height: 1.6; margin: 10px 0; }"
        + "</style>";

    private static final String NAVBAR = "<nav>"
        + "<a href=\"/\">Home</a>"
        + "<a href=\"/about\">About</a>"
        + "<a href=\"/classes\">Classes</a>"
        + "<a href=\"/contact\">Contact</a>"
        + "<a href=\"/logout\">Logout</a>"
        + "</nav>";

    private static final String LOGIN_PAGE = "<!doctype html><html><head><meta charset='utf-8'><title>Login</title>" + STYLE + "</head><body>"
        + "<header><h1>Login</h1></header>"
        + "<main>"
        + "<form method='POST' action='/login'>"
        + "<input type='text' name='username' placeholder='Username' required>"
        + "<input type='password' name='password' placeholder='Password' required>"
        + "<button type='submit'>Login</button>"
        + "</form>"
        + "</main>"
        + "<footer><p>(c) 2025 Yoga Wellness Management</p></footer></body></html>";

    private static final String LOGIN_FAILED_PAGE = "<!doctype html><html><head><meta charset='utf-8'><title>Login Failed</title>" + STYLE + "</head><body>"
        + "<header><h1>Login Failed</h1></header>"
        + "<main><p>Invalid username or password. Try again.</p><a href='/login'>Back to Login</a></main>"
        + "<footer><p>(c) 2025 Yoga Wellness Management</p></footer></body></html>";

    private static final String NOT_FOUND_PAGE = "<!doctype html><html><head><meta charset='utf-8'><title>404 Not Found</title>" + STYLE + "</head><body>"
        + "<header><h1>Page Not Found</h1></header>"
        + "<main><h2>Sorry, the page you requested does not exist.</h2></main>"
        + "<footer><p>(c) 2025 Yoga Wellness Management</p></footer></body></html>";

    private static String page(String title, String content) {
        return "<!doctype html><html><head><meta charset='utf-8'><title>" + title + "</title>" + STYLE + "</head><body>"
            + "<header><h1>" + title + "</h1>" + NAVBAR + "</header>"
            + "<main>" + content + "</main>"
            + "<footer><p>(c) 2025 Yoga Wellness Management</p></footer></body></html>";
    }

    public static void main(String[] args) {
        System.out.println("Starting Yoga Wellness Server on port " + PORT + " ...");
        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            System.out.println("✅ Open http://localhost:" + PORT + " in your browser");
            while (true) {
                Socket client = serverSocket.accept();
                new Thread(() -> handleClient(client)).start();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private static void handleClient(Socket socket) {
        try (
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            OutputStream out = socket.getOutputStream()
        ) {
            String requestLine = in.readLine();
            if (requestLine == null || requestLine.isEmpty()) { socket.close(); return; }

            String[] requestParts = requestLine.split(" ");
            String method = requestParts[0];
            String path = requestParts[1];

            if (path.endsWith(".jpg") || path.endsWith(".png") || path.endsWith(".css")) {
                File file = new File("static" + path);
                if (file.exists() && !file.isDirectory()) {
                    byte[] fileBytes = Files.readAllBytes(file.toPath());
                    String contentType = "application/octet-stream";
                    if (path.endsWith(".jpg")) contentType = "image/jpeg";
                    else if (path.endsWith(".png")) contentType = "image/png";
                    else if (path.endsWith(".css")) contentType = "text/css";

                    String headers = "HTTP/1.1 200 OK\r\n"
                        + "Content-Type: " + contentType + "\r\n"
                        + "Content-Length: " + fileBytes.length + "\r\n"
                        + "Connection: close\r\n\r\n";

                    out.write(headers.getBytes(StandardCharsets.UTF_8));
                    out.write(fileBytes);
                    out.flush();
                } else {
                    String response = "HTTP/1.1 404 Not Found\r\n\r\n";
                    out.write(response.getBytes(StandardCharsets.UTF_8));
                    out.flush();
                }
                return;
            }

            Map<String, String> headersMap = new HashMap<>();
            String line;
            int contentLength = 0;
            while ((line = in.readLine()) != null && !line.isEmpty()) {
                int idx = line.indexOf(":");
                if (idx != -1) {
                    String key = line.substring(0, idx).trim();
                    String value = line.substring(idx+1).trim();
                    headersMap.put(key, value);
                    if (key.equalsIgnoreCase("Content-Length")) contentLength = Integer.parseInt(value);
                }
            }

            String sessionId = null;
            if (headersMap.containsKey("Cookie")) {
                String cookies = headersMap.get("Cookie");
                for (String cookie : cookies.split(";")) {
                    String[] kv = cookie.trim().split("=");
                    if (kv[0].equals("sessionId")) sessionId = kv[1];
                }
            }

            String responseBody = "";
            String statusLine = "HTTP/1.1 200 OK\r\n";
            String setCookie = "";

            if (path.equals("/login")) {
                if (method.equals("GET")) {
                    responseBody = LOGIN_PAGE;
                } else if (method.equals("POST")) {
                    char[] bodyChars = new char[contentLength];
                    in.read(bodyChars);
                    String body = new String(bodyChars);
                    String[] params = body.split("&");
                    String username = "", password = "";
                    for (String param : params) {
                        String[] kv = param.split("=");
                        if (kv[0].equals("username")) username = URLDecoder.decode(kv[1], "UTF-8");
                        if (kv[0].equals("password")) password = URLDecoder.decode(kv[1], "UTF-8");
                    }
                    if (USERNAME.equals(username) && PASSWORD.equals(password)) {
                        sessionId = UUID.randomUUID().toString();
                        sessions.put(sessionId, username);
                        statusLine = "HTTP/1.1 302 Found\r\n";
                        setCookie = "Set-Cookie: sessionId=" + sessionId + "; Path=/; HttpOnly\r\n";
                        out.write((statusLine + setCookie + "Location: /\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                        out.flush();
                        return;
                    } else {
                        responseBody = LOGIN_FAILED_PAGE;
                    }
                }
            } else if (path.equals("/logout")) {
                if (sessionId != null) sessions.remove(sessionId);
                statusLine = "HTTP/1.1 302 Found\r\n";
                out.write((statusLine + "Location: /login\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
                return;
            } else {
                if (sessionId == null || !sessions.containsKey(sessionId)) {
                    statusLine = "HTTP/1.1 302 Found\r\n";
                    out.write((statusLine + "Location: /login\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                    out.flush();
                    return;
                }

                switch (path) {
                    case "/":
                        String homeContent = "<div class='hero'>"
                            + "<h2>Find Your Inner Peace & Balance</h2>"
                            + "<p><em>\"Yoga is the journey of the self, through the self, to the self.\" - The Bhagavad Gita</em></p>"
                            + "</div>"
                            + "<div style='padding: 20px;'>"
                            + "<img src='/hero-image.jpg' alt='Woman in a peaceful yoga pose' style='max-width: 500px; width: 100%; border-radius: 10px; margin-bottom: 20px;'>"
                            + "<h3>Your Sanctuary for Mind and Body</h3>"
                            + "<p>We're thrilled you've joined our community. Here, you can explore a variety of classes designed to nurture your body, calm your mind, and uplift your spirit. Start your journey with us today.</p>"
                            + "<a href='/classes' class='cta-button'>Explore Our Classes</a>"
                            + "</div>";
                        responseBody = page("Home", homeContent);
                        break;
                    case "/about": responseBody = page("About", "<p>Our mission is to spread health, peace, and harmony through yoga practices.</p>"); break;
                    case "/classes": responseBody = page("Classes", "<ul><li>Morning Yoga - 6:00 AM</li><li>Power Yoga - 8:00 AM</li><li>Meditation - 7:00 PM</li></ul>"); break;
                    case "/contact":
                        // --- UPDATED CONTACT PAGE CONTENT ---
                        String contactContent = "<div class='contact-container'>"
                            + "<div class='contact-card'>"
                            + "<h3>WELLNESS YOGA</h3>"
                            + "<p>📍 Odisha, Bhubaneswer 110023</p>"
                            + "<p>📞 9337203097</p>"
                            + "</div>"
                            + "<div class='contact-card'>"
                            + "<h3>Centurion University of technology and management </h3>"
                            + "<p>📍 22, jatni, Bhubaneswer-110001</p>"
                            + "<p>📞 9337203097, (9:00AM to 5:30PM IST)</p>"
                            + "<p>📧 ajaykumarbehera808@gmail.com</p>"
                            + "</div>"
                            + "</div>";
                        responseBody = page("Contact Us", contactContent);
                        break;
                    default: statusLine = "HTTP/1.1 404 Not Found\r\n"; responseBody = NOT_FOUND_PAGE;
                }
            }

            byte[] bodyBytes = responseBody.getBytes(StandardCharsets.UTF_8);
            String headers = statusLine
                + "Content-Type: text/html; charset=UTF-8\r\n"
                + (setCookie.isEmpty() ? "" : setCookie)
                + "Content-Length: " + bodyBytes.length + "\r\n"
                + "Connection: close\r\n\r\n";

            out.write(headers.getBytes(StandardCharsets.UTF_8));
            out.write(bodyBytes);
            out.flush();

        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            try { socket.close(); } catch (IOException ignored) {}
        }
    }
}