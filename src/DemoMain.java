import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/* =========================
   Subsystem 1: HTTP client
   ========================= */
interface HttpClient {
    HttpResponse get(String urlString) throws IOException;
}

class SimpleHttpClient implements HttpClient {
    @Override
    public HttpResponse get(String urlString) throws IOException {
        try {
            URL url = new URL(urlString);
            HttpURLConnection con = (HttpURLConnection) url.openConnection();
            con.setRequestMethod("GET");
            con.setConnectTimeout(10_000);
            con.setReadTimeout(10_000);
            return new HttpResponse(con);
        } catch (MalformedURLException e) {
            // unify under IOException as required by assignment
            throw new IOException("Invalid URL: " + urlString, e);
        }
    }
}

/* =========================
   Subsystem 2: Response handling
   ========================= */
class HttpResponse implements AutoCloseable {
    private final HttpURLConnection conn;

    HttpResponse(HttpURLConnection conn) {
        this.conn = conn;
    }

    int status() throws IOException {
        return conn.getResponseCode();
    }

    String body() throws IOException {
        var is = (status() >= 200 && status() < 300)
                ? conn.getInputStream()
                : conn.getErrorStream();
        if (is == null) return "";
        try (var in = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = in.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }

    @Override public void close() { conn.disconnect(); }
}

/* =========================
   Subsystem 3: JSON parsing
   (lightweight: extracts a top-level attribute)
   ========================= */
class SimpleJsonParser {

    /**
     * Extracts the FIRST occurrence of a top-level attribute.
     * Supports string values:   "attr":"value"
     * and simple numbers/bool:  "attr":123 / true / false / null  (returned as text)
     */
    public String extractFirstAttribute(String json, String attributeName) {
        Objects.requireNonNull(json, "json");
        Objects.requireNonNull(attributeName, "attributeName");

        // 1) try quoted string value
        Pattern pString = Pattern.compile("\"" + Pattern.quote(attributeName) + "\"\\s*:\\s*\"(.*?)\"");
        Matcher m1 = pString.matcher(json);
        if (m1.find()) return unescape(m1.group(1));

        // 2) try unquoted simple value (number, true, false, null)
        Pattern pBare = Pattern.compile("\"" + Pattern.quote(attributeName) + "\"\\s*:\\s*([\\-0-9.eE]+|true|false|null)");
        Matcher m2 = pBare.matcher(json);
        if (m2.find()) return m2.group(1);

        throw new IllegalArgumentException("Attribute not found: " + attributeName);
    }

    private String unescape(String s) {
        // Minimal unescape for common sequences
        return s.replace("\\\"", "\"")
                .replace("\\\\", "\\")
                .replace("\\n", "\n")
                .replace("\\r", "\r")
                .replace("\\t", "\t");
    }
}

/* =========================
   The FACADE
   ========================= */
class ApiFacade {
    private final HttpClient http;
    private final SimpleJsonParser parser = new SimpleJsonParser();

    public ApiFacade() {
        this.http = new SimpleHttpClient();
    }

    /**
     * Facade method required by assignment.
     * - GETs the URL
     * - If HTTP fails or URL invalid → throws IOException
     * - Finds FIRST attribute name in JSON → returns its value as String
     * - If attribute missing → throws IllegalArgumentException
     */
    public String getAttributeValueFromJson(String urlString, String attributeName)
            throws IllegalArgumentException, IOException {
        try (HttpResponse resp = http.get(urlString)) {
            int status = resp.status();
            String body = resp.body();
            if (status < 200 || status >= 300) {
                throw new IOException("HTTP " + status + " from " + urlString + " body=" + body);
            }
            return parser.extractFirstAttribute(body, attributeName);
        }
    }
}

/* =========================
   Demo / Client
   ========================= */
public class DemoMain {
    public static void main(String[] args) {
        ApiFacade api = new ApiFacade();

        // 1) Chuck Norris API — attribute "value" (the joke text)
        try {
            String joke = api.getAttributeValueFromJson(
                    "https://api.chucknorris.io/jokes/random", "value");
            System.out.println("Chuck Norris joke:");
            System.out.println(joke);
        } catch (IllegalArgumentException | IOException e) {
            System.out.println("Failed to fetch joke: " + e.getMessage());
        }

        // 2) Another API — FX rates; use a ROOT attribute like "base" or "date"
        try {
            String base = api.getAttributeValueFromJson(
                    "https://api.fxratesapi.com/latest", "base");
            String date = api.getAttributeValueFromJson(
                    "https://api.fxratesapi.com/latest", "date");
            System.out.println("\nFX base currency: " + base);
            System.out.println("FX date: " + date);
        } catch (IllegalArgumentException | IOException e) {
            System.out.println("Failed to fetch FX info: " + e.getMessage());
        }

        // 3) Quick error-handling demo (attribute missing)
        try {
            api.getAttributeValueFromJson("https://api.chucknorris.io/jokes/random", "no_such_attr");
        } catch (IllegalArgumentException iae) {
            System.out.println("\nExpected error (missing attribute): " + iae.getMessage());
        } catch (IOException ignored) { }
    }
}
