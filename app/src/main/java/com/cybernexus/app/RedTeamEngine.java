package com.cybernexus.app;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.HttpsURLConnection;

/**
 * Bounded, user-authorized security checks for one explicitly selected target.
 * This engine does not exploit services, authenticate, or access private data.
 */
final class RedTeamEngine {
    private RedTeamEngine() {}

    static String run(Context context, int mode, String target) throws Exception {
        if (mode == 0) return assessWebsite(target);
        if (mode == 1) return assessNetworkHost(target);
        if (mode == 2) return assessOwnAndroidApp(context);
        throw new IllegalArgumentException("Unknown assessment type.");
    }

    private static String assessWebsite(String raw) throws Exception {
        String candidate = raw.contains("://") ? raw : "https://" + raw;
        URI uri = new URI(candidate);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getHost().length() > 253) {
            throw new IllegalArgumentException("Enter one valid HTTPS URL without embedded credentials.");
        }

        HttpsURLConnection connection = (HttpsURLConnection) uri.toURL().openConnection();
        connection.setRequestMethod("HEAD");
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setInstanceFollowRedirects(false);
        try {
            int status = connection.getResponseCode();
            StringBuilder out = new StringBuilder();
            out.append("ASSESSMENT: HTTPS configuration review\n");
            out.append("TARGET: ").append(uri.getHost()).append("\n");
            out.append("METHOD: One HTTPS HEAD request; no form submission or exploit attempts.\n");
            out.append("EVIDENCE: HTTP status ").append(status).append("; TLS handshake completed.\n");
            if (status >= 300 && status < 400) {
                out.append("REDIRECT: ").append(connection.getHeaderField("Location")).append("\n");
            }

            String[] headers = {"Strict-Transport-Security", "Content-Security-Policy",
                    "X-Content-Type-Options", "X-Frame-Options", "Referrer-Policy", "Permissions-Policy"};
            int missing = 0;
            out.append("HEADER REVIEW:\n");
            for (String header : headers) {
                String value = connection.getHeaderField(header);
                boolean present = value != null && !value.trim().isEmpty();
                if (!present) missing++;
                out.append(present ? "[PRESENT] " : "[NOT OBSERVED] ").append(header);
                if (present) out.append(": ").append(value.length() > 110
                        ? value.substring(0, 107) + "..." : value);
                out.append("\n");
            }
            out.append("RISK: ").append(missing == 0
                    ? "No missing headers observed in this limited review; not a full security clearance."
                    : missing + " recommended headers were not observed. These are potential hardening findings, not proof of exploitability.")
                    .append("\n");
            out.append("STATUS: ").append(status >= 200 && status < 400
                    ? "CHECK COMPLETED" : "RESPONSE NEEDS REVIEW");
            return out.toString();
        } finally {
            connection.disconnect();
        }
    }

    private static String assessNetworkHost(String raw) throws Exception {
        String host = raw.trim();
        if (host.contains("://") || host.contains("/") || host.contains(" ") || host.length() > 253) {
            throw new IllegalArgumentException("Enter one hostname or IP address only. Subnets and URL paths are not accepted.");
        }
        InetAddress address = InetAddress.getByName(host);
        int[] ports = {21, 22, 80, 443, 445, 3389};
        StringBuilder out = new StringBuilder();
        out.append("ASSESSMENT: Single-host TCP reachability check\n");
        out.append("AUTHORIZATION: User confirmed ownership or explicit permission\n");
        out.append("TARGET: ").append(host).append(" (").append(address.getHostAddress()).append(")\n");
        out.append("METHOD: Six fixed TCP connection checks; no exploitation or banner grabbing.\n");
        List<Integer> open = new ArrayList<>();
        for (int port : ports) {
            boolean reachable = false;
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(address, port), 650);
                reachable = true;
            } catch (java.net.SocketTimeoutException | java.net.ConnectException ignored) {
                // A closed or filtered port is an expected result of this limited check.
            }
            out.append(reachable ? "[ACCEPTING] " : "[NOT REACHABLE] ")
                    .append("TCP/").append(port).append("\n");
            if (reachable) open.add(port);
        }
        out.append("FINDINGS: ").append(open.isEmpty()
                ? "No tested port accepted a connection."
                : "Connections accepted on TCP ports " + open + ".").append("\n");
        out.append("LIMITATION: Only ports 21, 22, 80, 443, 445 and 3389 were checked. Not a complete port scan or vulnerability test.\n");
        out.append("STATUS: CHECK COMPLETED");
        return out.toString();
    }

    private static String assessOwnAndroidApp(Context context) throws Exception {
        PackageInfo info = context.getPackageManager().getPackageInfo(
                context.getPackageName(), PackageManager.GET_PERMISSIONS);
        StringBuilder out = new StringBuilder();
        out.append("ASSESSMENT: CYBERNEXUS Android app permission self-audit\n");
        out.append("TARGET: This installed CYBERNEXUS app only\n");
        out.append("PLATFORM: Android ").append(Build.VERSION.RELEASE)
                .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        String[] permissions = info.requestedPermissions;
        if (permissions == null || permissions.length == 0) {
            out.append("FINDINGS: No requested permissions were declared.\n");
        } else {
            out.append("DECLARED PERMISSIONS:\n");
            for (String permission : permissions) {
                boolean granted = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
                out.append(granted ? "[GRANTED] " : "[NOT GRANTED] ")
                        .append(permission).append("\n");
            }
        }
        out.append("LIMITATION: Android restricts inspection of other installed apps. This does not scan the device for malware, audit other apps, or test OS vulnerabilities.\n");
        out.append("STATUS: SELF-AUDIT COMPLETED");
        return out.toString();
    }
}
