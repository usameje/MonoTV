package android.net;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * JVM-test stand-in for the platform's {@code Uri}: only what building a launcher link needs. Exists because
 * android.jar's copy is a stub whose methods return null.
 */
public class Uri {
    private final String text;

    private Uri(String text) {
        this.text = text;
    }

    public static Uri parse(String text) {
        return new Uri(text);
    }

    public Builder buildUpon() {
        return new Builder(text);
    }

    public String getQueryParameter(String name) {
        int query = text.indexOf('?');
        if (query < 0) return null;
        for (String pair : text.substring(query + 1).split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts[0].equals(name)) return URLDecoder.decode(parts[1], StandardCharsets.UTF_8);
        }
        return null;
    }

    @Override
    public String toString() {
        return text;
    }

    public static final class Builder {
        private final StringBuilder text;

        private Builder(String text) {
            this.text = new StringBuilder(text);
        }

        public Builder appendQueryParameter(String name, String value) {
            text.append(text.indexOf("?") < 0 ? '?' : '&').append(name).append('=')
                .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
            return this;
        }

        public Uri build() {
            return new Uri(text.toString());
        }
    }
}
