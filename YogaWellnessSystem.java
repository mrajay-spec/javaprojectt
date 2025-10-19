import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Single-file Java webserver demo for a Yoga Wellness Management System.
 *
 * Features:
 * - /register : create account (email must be unique)
 * - /login    : login (only available if at least one user registered)
 * - protected pages: / , /blog , /contact , /pricing , /live
 * - /logout   : logout (clears session)
 *
 * Data is stored in-memory. Suitable for local testing/demo only.
 */
public class YogaWellnessSystem {

    private static final int PORT = 8080;

    // In-memory user store: email -> User
    private static final Map<String, User> users = new HashMap<>();

    // In-memory sessions: sessionId -> email
    private static final Map<String, String> sessions = new HashMap<>();

    // In-memory contact details (single saved contact info, demo)
    private static ContactDetails contactDetails = new ContactDetails("","", "","", "","");

    // Simple CSS
    private static final String STYLE =
        "<style>"
        + "body{font-family:Arial,Helvetica,sans-serif;margin:0;padding:0;background:#f6f9f8;color:#222}"
        + "header{background:#0b7a6f;color:#fff;padding:15px;text-align:center}"
        + "nav{margin-top:8px}"
        + "nav a{color:#fff;margin:0 10px;text-decoration:none;font-weight:bold}"
        + ".container{max-width:900px;margin:30px auto;padding:20px;background:#fff;border-radius:8px;box-shadow:0 2px 6px rgba(0,0,0,0.08)}"
        + "form{max-width:520px;margin:10px auto}"
        + "input[type=text],input[type=password],input[type=email],textarea{width:100%;padding:10px;margin:8px 0;border:1px solid #ccc;border-radius:4px}"
        + "button{background:#0b7a6f;color:#fff;padding:10px 16px;border:none;border-radius:4px;cursor:pointer}"
        + "footer{background:#083f37;color:#fff;padding:10px;text-align:center;margin-top:20px}"
        + ".small{font-size:0.9em;color:#555}"
        + ".row{display:flex;gap:12px}"
        + ".col{flex:1}"
        + ".card{background:#f1fbf8;padding:12px;border-radius:6px;margin:8px 0}"
        + "</style>";

    private static final String NAVBAR_LOGGED =
        "<nav>"
        + "<a href=\"/\">Home</a>"
        + "<a href=\"/blog\">Blog</a>"
        + "<a href=\"/live\">Live Classes</a>"
        + "<a href=\"/pricing\">Pricing</a>"
        + "<a href=\"/contact\">Contact</a>"
        + "<a href=\"/logout\">Logout</a>"
        + "</nav>";

    private static final String NAVBAR_PUBLIC =
        "<nav>"
        + "<a href=\"/register\">Register</a>"
        + "<a href=\"/login\">Login</a>"
        + "</nav>";

    public static void main(String[] args) {
        System.out.println("Starting Yoga Wellness System on port " + PORT + " ...");
        try (ServerSocket server = new ServerSocket(PORT)) {
            System.out.println("Open http://localhost:" + PORT + " in your browser.");
            while (true) {
                Socket sock = server.accept();
                new Thread(() -> handle(sock)).start();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    // === Core request handling ===
    private static void handle(Socket socket) {
        try (
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            OutputStream out = socket.getOutputStream()
        ) {
            String requestLine = in.readLine();
            if (requestLine == null || requestLine.isEmpty()) { socket.close(); return; }

            String[] reqParts = requestLine.split(" ");
            String method = reqParts[0];
            String rawPath = reqParts.length > 1 ? reqParts[1] : "/";

            // Read headers
            Map<String, String> headers = new HashMap<>();
            String line;
            int contentLength = 0;
            while ((line = in.readLine()) != null && !line.isEmpty()) {
                int idx = line.indexOf(":");
                if (idx > -1) {
                    String key = line.substring(0, idx).trim();
                    String val = line.substring(idx + 1).trim();
                    headers.put(key, val);
                    if (key.equalsIgnoreCase("Content-Length")) {
                        try { contentLength = Integer.parseInt(val); } catch (NumberFormatException ignored) {}
                    }
                }
            }

            // Parse cookie if any
            String sessionId = null;
            if (headers.containsKey("Cookie")) {
                String[] cookies = headers.get("Cookie").split(";");
                for (String c : cookies) {
                    String[] kv = c.trim().split("=",2);
                    if (kv.length==2 && kv[0].equals("sessionId")) sessionId = kv[1];
                }
            }

            // Strip query params
            String path = rawPath;
            String query = "";
            int qidx = rawPath.indexOf("?");
            if (qidx >= 0) {
                path = rawPath.substring(0, qidx);
                query = rawPath.substring(qidx + 1);
            }

            // If path is empty, set to /
            if (path.isEmpty()) path = "/";

            // Body if POST
            String body = "";
            if (method.equals("POST") && contentLength > 0) {
                char[] buf = new char[contentLength];
                int read = 0;
                while (read < contentLength) {
                    int r = in.read(buf, read, contentLength - read);
                    if (r == -1) break;
                    read += r;
                }
                body = new String(buf, 0, Math.max(0, read));
            }

            // Route handling
            String response = "";
            String status = "HTTP/1.1 200 OK\r\n";
            String extraHeaders = "";

            // If no user registered yet, redirect login to register
            boolean anyUser = !users.isEmpty();

            if (path.equals("/register")) {
                if (method.equals("GET")) {
                    response = page("Register", NAVBAR_PUBLIC, registerForm(""));
                } else if (method.equals("POST")) {
                    Map<String,String> params = parseForm(body);
                    String name = params.getOrDefault("name","");
                    String email = params.getOrDefault("email","");
                    String password = params.getOrDefault("password","");
                    if (email.isEmpty() || password.isEmpty() || name.isEmpty()) {
                        response = page("Register", NAVBAR_PUBLIC, registerForm("All fields required."));
                    } else if (users.containsKey(email)) {
                        response = page("Register", NAVBAR_PUBLIC, registerForm("Email already registered."));
                    } else {
                        users.put(email, new User(name, email, password));
                        // After registration, redirect to login
                        status = "HTTP/1.1 302 Found\r\n";
                        extraHeaders = "Location: /login\r\n\r\n";
                        writeRaw(out, status + extraHeaders);
                        socket.close();
                        return;
                    }
                }
            } else if (path.equals("/login")) {
                // If no user exists, redirect to register
                if (!anyUser) {
                    status = "HTTP/1.1 302 Found\r\n";
                    extraHeaders = "Location: /register\r\n\r\n";
                    writeRaw(out, status + extraHeaders);
                    socket.close();
                    return;
                }

                if (method.equals("GET")) {
                    response = page("Login", NAVBAR_PUBLIC, loginForm(""));
                } else if (method.equals("POST")) {
                    Map<String,String> params = parseForm(body);
                    String email = params.getOrDefault("email","");
                    String password = params.getOrDefault("password","");
                    if (users.containsKey(email) && users.get(email).password.equals(password)) {
                        // success -> create session
                        String sid = UUID.randomUUID().toString();
                        sessions.put(sid, email);
                        status = "HTTP/1.1 302 Found\r\n";
                        extraHeaders = "Set-Cookie: sessionId=" + sid + "; Path=/; HttpOnly\r\n";
                        extraHeaders += "Location: /\r\n\r\n";
                        writeRaw(out, status + extraHeaders);
                        socket.close();
                        return;
                    } else {
                        response = page("Login", NAVBAR_PUBLIC, loginForm("Invalid credentials."));
                    }
                }
            } else if (path.equals("/logout")) {
                if (sessionId != null && sessions.containsKey(sessionId)) {
                    sessions.remove(sessionId);
                }
                status = "HTTP/1.1 302 Found\r\n";
                extraHeaders = "Set-Cookie: sessionId=deleted; Path=/; Max-Age=0\r\n";
                extraHeaders += "Location: /login\r\n\r\n";
                writeRaw(out, status + extraHeaders);
                socket.close();
                return;
            } else {
                // Protected pages - require session
                if (sessionId == null || !sessions.containsKey(sessionId)) {
                    // redirect to login
                    status = "HTTP/1.1 302 Found\r\n";
                    extraHeaders = "Location: /login\r\n\r\n";
                    writeRaw(out, status + extraHeaders);
                    socket.close();
                    return;
                }

                // user is authenticated
                String email = sessions.get(sessionId);
                User user = users.get(email);
                String nav = NAVBAR_LOGGED;

    if (path.equals("/") || path.equals("/index.html")) {
        String content = "<div class='container'><h2>Welcome, " + escape(user.name) + "!</h2>"
            + "<img src='images/C:\\Users\\HP\\Desktop\\javaprojectt\\images\\yoga_photo.jpg' alt='Yoga Image' style='width:400px; border-radius:10px; display:block; margin:20px auto;'>"
            + "<p style=\"font-size:18px;\">Start your yoga wellness journey with our classes, blogs and live sessions.<br><br><br>Starting your yoga journey is an exciting and amazing adventure. But it’s a lifelong\r\n"
                                            + "journey where we have to overcome many obstacles & sustain our goal. Not\r\n"
                                            + "change the goal and forget the vision. Before journey begins, we should take the\r\n"
                                            + "first (1st) step very carefully. It should be in right direction and value-based. Yoga\r\n"
                                            + "is not merely fun-fit workout. It’s an internal journey towards within; to\r\n"
                                            + "experience and understand the ultimate goal of life. How can I get freedom,\r\n"
                                            + "Peace and harmony in my life? How Yoga will be useful and helpful to our\r\n"
                                            + "modern life?</p></div>";
        response = page("Home", nav, content);
    } else if (path.equals("/blog")) {
                    String content = "<div class='container'><h2>Blog</h2>"
                        + "<div class='card'><h3>Starting Yoga: Tips for Beginners</h3><p class='small'>Practice daily, start slow, focus on breath. <br>1. Begin with the Basics\n" + //
                                                        "\n" + //
                                                        "Start with simple postures like Tadasana (Mountain Pose), Vrikshasana (Tree Pose), and Bhujangasana (Cobra Pose).\n" + //
                                                        "Avoid advanced asanas until you gain strength and flexibility.\n" + //
                                                        "\n" + //
                                                        "<br>2. Focus on Breathing\n" + //
                                                        "\n" + //
                                                        "Breathing (Pranayama) is the heart of yoga.\n" + //
                                                        "Practice deep, slow, and mindful breathing to calm your mind and improve concentration.\n" + //
                                                        "\n" + //
                                                        "<br>3. Warm-Up Before Practice\n" + //
                                                        "\n" + //
                                                        "Always do light stretching or Sukshma Vyayama (gentle exercises) to loosen your body and prevent injuries.\n" + //
                                                        "\n" + //
                                                        "<br>4. Be Consistent\n" + //
                                                        "\n" + //
                                                        "Practice daily — even 10–15 minutes can make a difference.\n" + //
                                                        "Consistency is more important than intensity.\n" + //
                                                        "\n" + //
                                                        "<br>5. Choose a Peaceful Environment\n" + //
                                                        "\n" + //
                                                        "Find a quiet, clean, and well-ventilated space for your yoga practice to enhance focus and relaxation.\n" + //
                                                        "\n" + //
                                                        "<br>6. Use a Yoga Mat\n" + //
                                                        "\n" + //
                                                        "A non-slip yoga mat provides comfort and stability, especially for balance poses.\n" + //
                                                        "\n" + //
                                                        "<br>7. Listen to Your Body\n" + //
                                                        "\n" + //
                                                        "Do not push yourself too hard.\n" + //
                                                        "If you feel pain or dizziness, stop and rest. Yoga is about awareness, not competition.\n" + //
                                                        "\n" + //
                                                        "<br>8. Learn from a Qualified Instructor\n" + //
                                                        "\n" + //
                                                        "If possible, start under the guidance of a certified yoga teacher — either in-person or online — to ensure proper alignment and technique.\n" + //
                                                        "\n" + //
                                                        "<br>9. Combine Yoga with a Healthy Lifestyle\n" + //
                                                        "\n" + //
                                                        "Eat light and nutritious food, stay hydrated, and maintain a positive mindset. Yoga is a way of life, not just exercise.\n" + //
                                                        "\n" + //
                                                        "<br>10. End with Relaxation\n" + //
                                                        "\n" + //
                                                        "Always conclude with Shavasana (Corpse Pose) to relax your body and absorb the benefits of your practice.</p></div>"
                        + "<div class='card'><h3>Meditation for Mental Health</h3><p class='small'>5-10 minutes daily practice helps improve focus.</p></div>"
                        + "</div>";
                    response = page("Blog", nav, content);
                } else if (path.equals("/live")) {
                    String content = "<div class='container'><h2>Live Classes</h2>"
                        + "<div class='card'><strong>Morning Flow</strong><p>06:00 - 07:00 AM | Instructor: Maya</p><button onclick=\"alert('Join link placeholder')\">Join</button></div>"
                        + "<div class='card'><strong>Evening Relax</strong><p>07:00 - 08:00 PM | Instructor: Ravi</p><button onclick=\"alert('Join link placeholder')\">Join</button></div>"
                        + "</div>";
                    response = page("Live Classes", nav, content);
                } else if (path.equals("/pricing")) {
                    String content = "<div class='container'><h2>Pricing Plans</h2>"
                        + "<div class='row'><div class='col card'><h3>Monthly</h3><p>₹999 / month</p></div><div class='col card'><h3>Yearly</h3><p>₹9999 / year (2 months free)</p></div></div>"
                        + "</div>";
                    response = page("Pricing", nav, content);
                } else if (path.equals("/contact")) {
                    if (method.equals("GET")) {
                        String cd = contactDetails.isEmpty() ? "<p class='small'>No contact details set yet.</p>"
                            : ("<p><strong>Phone:</strong> " + escape(contactDetails.mobile) + "<br>"
                                + "<strong>Email:</strong> " + escape(contactDetails.email) + "<br>"
                                + "<strong>Location:</strong> " + escape(contactDetails.location) + "<br>"
                                + "<strong>Instagram:</strong> " + escape(contactDetails.instagram) + "<br>"
                                + "<strong>Twitter:</strong> " + escape(contactDetails.twitter) + "<br>"
                                + "<strong>Facebook:</strong> " + escape(contactDetails.facebook) + "</p>");
                        String form = "<form method='POST' action='/contact'>"
                            + "<input type='text' name='mobile' placeholder='Mobile number' value='" + escape(contactDetails.mobile) + "'>"
                            + "<input type='email' name='email' placeholder='Email' value='" + escape(contactDetails.email) + "'>"
                            + "<input type='text' name='location' placeholder='Location' value='" + escape(contactDetails.location) + "'>"
                            + "<input type='text' name='instagram' placeholder='Instagram' value='" + escape(contactDetails.instagram) + "'>"
                            + "<input type='text' name='twitter' placeholder='Twitter' value='" + escape(contactDetails.twitter) + "'>"
                            + "<input type='text' name='facebook' placeholder='Facebook' value='" + escape(contactDetails.facebook) + "'>"
                            + "<button type='submit'>Save Contact Details</button></form>";
                        String content = "<div class='container'><h2>Contact</h2>" + cd + form + "</div>";
                        response = page("Contact", nav, content);
                    } else if (method.equals("POST")) {
                        Map<String,String> params = parseForm(body);
                        contactDetails.mobile = params.getOrDefault("mobile", "");
                        contactDetails.email = params.getOrDefault("email", "");
                        contactDetails.location = params.getOrDefault("location", "");
                        contactDetails.instagram = params.getOrDefault("instagram", "");
                        contactDetails.twitter = params.getOrDefault("twitter", "");
                        contactDetails.facebook = params.getOrDefault("facebook", "");
                        // after save, redirect to /contact (GET)
                        status = "HTTP/1.1 302 Found\r\n";
                        extraHeaders = "Location: /contact\r\n\r\n";
                        writeRaw(out, status + extraHeaders);
                        socket.close();
                        return;
                    } else {
                        response = page("Contact", nav, "<div class='container'><p>Unsupported method</p></div>");
                    }
                } else {
                    status = "HTTP/1.1 404 Not Found\r\n";
                    response = page("404", nav, "<div class='container'><h2>Page not found</h2></div>");
                }
            }

            // send response
            byte[] bodyBytes = response.getBytes(StandardCharsets.UTF_8);
            String headersOut = status
                + "Content-Type: text/html; charset=UTF-8\r\n"
                + "Content-Length: " + bodyBytes.length + "\r\n"
                + "Connection: close\r\n\r\n";
            writeRaw(out, headersOut);
            out.write(bodyBytes);
            out.flush();

        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            try { socket.close(); } catch (IOException ignore) {}
        }
    }

    // Helper: write headers/plain text immediately
    private static void writeRaw(OutputStream out, String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    // === Helpers and small HTML fragments ===

   // Removed duplicate STYLE declaration

    private static String page(String title, String nav, String contentHtml) {
        return "<!doctype html><html><head><meta charset='utf-8'><title>" + escape(title) + "</title>" + STYLE + "</head>"
            + "<body><header><h1>Yoga Wellness Management</h1>" + nav + "</header>" + contentHtml
            + "<footer><p>(c) 2025 Yoga Wellness Management</p></footer></body></html>";
    }

    private static String registerForm(String message) {
        String msg = message.isEmpty() ? "" : "<p style='color:red'>" + escape(message) + "</p>";
        return "<div class='container'><h2>Register</h2>" + msg
            + "<form method='POST' action='/register'>"
            + "<input type='text' name='name' placeholder='Full name' required>"
            + "<input type='email' name='email' placeholder='Email' required>"
            + "<input type='password' name='password' placeholder='Password' required>"
            + "<button type='submit'>Register</button></form></div>";
    }

    private static String loginForm(String message) {
        String msg = message.isEmpty() ? "" : "<p style='color:red'>" + escape(message) + "</p>";
        return "<div class='container'><h2>Login</h2>" + msg
            + "<form method='POST' action='/login'>"
            + "<input type='email' name='email' placeholder='Email' required>"
            + "<input type='password' name='password' placeholder='Password' required>"
            + "<button type='submit'>Login</button></form></div>";
    }

    // parse application/x-www-form-urlencoded body
    private static Map<String,String> parseForm(String body) {
        Map<String,String> map = new HashMap<>();
        if (body == null || body.isEmpty()) return map;
        String[] pairs = body.split("&");
        for (String p : pairs) {
            String[] kv = p.split("=",2);
            if (kv.length == 2) {
                map.put(urlDecode(kv[0]), urlDecode(kv[1]));
            }
        }
        return map;
    }

    private static String urlDecode(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); } catch (UnsupportedEncodingException e) { return s; }
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");
    }

    // === Simple data classes ===
    static class User {
        String name;
        String email;
        String password;
        User(String n, String e, String p) { name = n; email = e; password = p; }
    }

    static class ContactDetails {
        String mobile, email, location, instagram, twitter, facebook;
        ContactDetails(String m, String e, String l, String ig, String tw, String fb) {
            mobile = m; email = e; location = l; instagram = ig; twitter = tw; facebook = fb;
        }
        boolean isEmpty() { return (mobile+email+location+instagram+twitter+facebook).trim().isEmpty(); }
    }
}
