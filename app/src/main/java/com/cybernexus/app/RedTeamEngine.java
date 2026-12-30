package com.cybernexus.app;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.net.HttpURLConnection;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;

/**
 * Executes bounded, non-destructive checks against one explicitly selected,
 * user-authorized target. No exploitation, authentication attempts, data
 * extraction, persistence, evasion, or destructive requests are performed.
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
                || uri.getUserInfo() != null || uri.getHost().length() > 253
                || uri.getPort() > 65535) {
            throw new IllegalArgumentException("Enter one valid HTTPS URL without embedded credentials.");
        }

        String host = uri.getHost();
        InetAddress[] resolved = InetAddress.getAllByName(host);
        HttpsURLConnection connection = (HttpsURLConnection) uri.toURL().openConnection();
        connection.setRequestMethod("HEAD");
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setInstanceFollowRedirects(false);
        try {
            int status = connection.getResponseCode();
            StringBuilder out = new StringBuilder();
            out.append("ASSESSMENT: Live HTTPS security configuration review\n");
            out.append("TARGET: ").append(host).append("\n");
            out.append("EXECUTION: DNS lookup and one HTTPS HEAD request completed.\n");
            out.append("DNS RESULTS:\n");
            for (int i = 0; i < resolved.length && i < 8; i++) {
                out.append("• ").append(resolved[i].getHostAddress()).append("\n");
            }
            out.append("HTTP STATUS: ").append(status).append("\n");
            out.append("TLS CIPHER: ").append(connection.getCipherSuite()).append("\n");

            try {
                Certificate[] chain = connection.getServerCertificates();
                if (chain.length > 0 && chain[0] instanceof X509Certificate) {
                    X509Certificate cert = (X509Certificate) chain[0];
                    Date expiry = cert.getNotAfter();
                    long daysLeft = (expiry.getTime() - System.currentTimeMillis()) / 86400000L;
                    out.append("TLS CERTIFICATE SUBJECT: ").append(cert.getSubjectX500Principal()).append("\n");
                    out.append("TLS CERTIFICATE ISSUER: ").append(cert.getIssuerX500Principal()).append("\n");
                    out.append("TLS CERTIFICATE EXPIRES: ")
                            .append(new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(expiry))
                            .append(" (").append(daysLeft).append(" days remaining)\n");
                    if (daysLeft < 0) out.append("[HIGH] TLS certificate is expired.\n");
                    else if (daysLeft <= 30) out.append("[MEDIUM] TLS certificate expires within 30 days.\n");
                }
            } catch (Exception certError) {
                out.append("TLS CERTIFICATE DETAILS: Not available from this connection.\n");
            }

            if (status >= 300 && status < 400) {
                out.append("REDIRECT: ").append(connection.getHeaderField("Location")).append("\n");
            }
            String[] headers = {"Strict-Transport-Security", "Content-Security-Policy",
                    "X-Content-Type-Options", "X-Frame-Options", "Referrer-Policy", "Permissions-Policy"};
            int missing = 0;
            out.append("SECURITY HEADER REVIEW:\n");
            for (String header : headers) {
                String value = connection.getHeaderField(header);
                boolean present = value != null && !value.trim().isEmpty();
                if (!present) missing++;
                out.append(present ? "[PRESENT] " : "[NOT OBSERVED] ").append(header);
                if (present) out.append(": ").append(value.length() > 110
                        ? value.substring(0, 107) + "..." : value);
                out.append("\n");
            }
            out.append("FINDINGS: ").append(missing == 0
                    ? "All six reviewed headers were observed. This is not a full security clearance."
                    : missing + " reviewed security headers were not observed; verify whether each is appropriate for this site.")
                    .append("\n");
            out.append("SAFETY: Read-only HTTP request; no forms, credentials, payloads or exploit attempts.\n");
            out.append("STATUS: CHECK COMPLETED");
            return out.toString();
        } finally {
            connection.disconnect();
        }
    }

    private static String assessNetworkHost(String raw) throws Exception {
        String host = raw.trim();
        if (host.contains("://") || host.contains("/") || host.contains(" ")
                || host.length() > 253 || host.contains("*")) {
            throw new IllegalArgumentException("Enter one hostname or IP address only. Subnets and URL paths are not accepted.");
        }
        InetAddress[] addresses = InetAddress.getAllByName(host);
        InetAddress address = addresses[0];
        int[] ports = {21, 22, 23, 25, 53, 80, 110, 143, 443, 445, 587, 993, 995, 1433, 3306, 3389, 5432, 8080, 8443};
        StringBuilder out = new StringBuilder();
        out.append("ASSESSMENT: Live single-host TCP exposure check\n");
        out.append("AUTHORIZATION: User confirmed ownership or explicit permission\n");
        out.append("TARGET: ").append(host).append("\n");
        out.append("DNS ADDRESSES:\n");
        for (int i = 0; i < addresses.length && i < 8; i++) {
            out.append("• ").append(addresses[i].getHostAddress()).append("\n");
        }
        out.append("EXECUTION: TCP connection attempts to 19 predefined ports; no payloads or banner grabbing.\n");
        List<Integer> open = new ArrayList<>();
        for (int port : ports) {
            boolean reachable = false;
            try (Socket socket = new Socket()) {
                socket.connect(new InetSocketAddress(address, port), 900);
                reachable = true;
            } catch (java.io.IOException ignored) {
                // Closed, filtered, or unreachable ports are reported as not reachable.
            }
            out.append(reachable ? "[ACCEPTING] " : "[NOT REACHABLE] ")
                    .append("TCP/").append(port).append("\n");
            if (reachable) open.add(port);
        }
        out.append("FINDINGS: ").append(open.isEmpty()
                ? "No tested port accepted a connection."
                : "Connections accepted on TCP ports " + open + ".")
                .append("\n");
        out.append("LIMITATION: A reachable port does not prove a vulnerability. Only this single host and listed ports were checked.\n");
        out.append("SAFETY: Connection establishment only; no login, exploit, service interrogation or data access.\n");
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

    /**
     * Read-only web baseline for a primary HTTPS URL and an explicit hostname allowlist.
     * Does not crawl, submit forms, authenticate, fuzz, exploit, or follow redirects.
     */
    static String runWebsiteScope(String primaryUrl, List<String> approvedHosts) throws Exception {
        URI primary = new URI(primaryUrl);
        if (!"https".equalsIgnoreCase(primary.getScheme()) || primary.getHost() == null
                || primary.getUserInfo() != null || primary.getRawQuery() != null
                || primary.getRawFragment() != null) {
            throw new IllegalArgumentException("Primary target must be a clean HTTPS URL.");
        }
        if (approvedHosts == null || approvedHosts.isEmpty() || approvedHosts.size() > 21) {
            throw new IllegalArgumentException("Provide the primary host and no more than 20 explicitly approved additional hosts.");
        }
        String primaryHost = primary.getHost().toLowerCase(Locale.ROOT);
        StringBuilder report = new StringBuilder();
        report.append("ENGAGEMENT: WEB-PT-001\\n");
        report.append("METHOD: Bounded, read-only website configuration baseline\\n");
        report.append("PRIMARY TARGET: ").append(primary.toString()).append("\\n");
        report.append("HOSTS IN ALLOWLIST: ").append(approvedHosts.size()).append("\\n");
        report.append("SCOPE CONTROL: Only exact hostnames entered by the operator are contacted. No subdomain discovery.\\n");
        int completed = 0;
        for (String rawHost : approvedHosts) {
            String host = rawHost == null ? "" : rawHost.trim().toLowerCase(Locale.ROOT);
            if (host.isEmpty()) continue;
            if (host.contains("://") || host.contains("/") || host.contains("*") || host.contains("@")
                    || host.contains(" ") || host.length() > 253 || host.contains(":")) {
                report.append("\\n[SKIPPED] Invalid hostname scope entry: ").append(host).append("\\n");
                continue;
            }
            report.append("\\n==================================================\\n");
            report.append("HOST: ").append(host).append("\\n");
            try {
                InetAddress[] addresses = InetAddress.getAllByName(host);
                report.append("DNS: ");
                for (int i=0; i<addresses.length && i<8; i++) {
                    if (i>0) report.append(", ");
                    report.append(addresses[i].getHostAddress());
                }
                report.append("\\n");
                URL root = new URL("https://" + host + "/");
                HttpsURLConnection connection = (HttpsURLConnection) root.openConnection();
                connection.setRequestMethod("HEAD");
                connection.setConnectTimeout(6000);
                connection.setReadTimeout(6000);
                connection.setInstanceFollowRedirects(false);
                connection.setRequestProperty("User-Agent", "CYBERNEXUS-Authorized-Security-Review/1.0");
                try {
                    int status = connection.getResponseCode();
                    report.append("HTTPS HEAD STATUS: ").append(status).append("\\n");
                    report.append("TLS CIPHER: ").append(connection.getCipherSuite()).append("\\n");
                    Certificate[] chain = connection.getServerCertificates();
                    if (chain.length > 0 && chain[0] instanceof X509Certificate) {
                        X509Certificate cert = (X509Certificate) chain[0];
                        long days = (cert.getNotAfter().getTime()-System.currentTimeMillis())/86400000L;
                        report.append("CERTIFICATE SUBJECT: ").append(cert.getSubjectX500Principal()).append("\\n");
                        report.append("CERTIFICATE ISSUER: ").append(cert.getIssuerX500Principal()).append("\\n");
                        report.append("CERTIFICATE EXPIRES: ").append(new SimpleDateFormat("yyyy-MM-dd",Locale.US).format(cert.getNotAfter()))
                                .append(" (").append(days).append(" days remaining)\\n");
                        if (days < 0) report.append("[HIGH] Certificate expired.\\n");
                        else if (days <= 30) report.append("[MEDIUM] Certificate expires within 30 days.\\n");
                    }
                    String[] headers = {"Strict-Transport-Security","Content-Security-Policy",
                            "X-Content-Type-Options","X-Frame-Options","Referrer-Policy","Permissions-Policy"};
                    report.append("SECURITY HEADERS:\\n");
                    for (String name : headers) {
                        String value = connection.getHeaderField(name);
                        report.append(value == null || value.trim().isEmpty() ? "[NOT OBSERVED] " : "[PRESENT] ")
                                .append(name);
                        if (value != null && !value.trim().isEmpty()) report.append(": ").append(value.length()>180?value.substring(0,177)+"...":value);
                        report.append("\\n");
                    }
                    String location = connection.getHeaderField("Location");
                    if (status >= 300 && status < 400 && location != null) {
                        report.append("REDIRECT LOCATION (NOT FOLLOWED): ").append(location).append("\\n");
                    }
                } finally {
                    connection.disconnect();
                }
                String[] publicFiles = {"/robots.txt","/security.txt","/.well-known/security.txt","/sitemap.xml"};
                report.append("PUBLIC DISCOVERY FILES (GET, max 4 KB each):\\n");
                for (String path : publicFiles) {
                    HttpURLConnection fileConnection = (HttpURLConnection) new URL("https://" + host + path).openConnection();
                    fileConnection.setRequestMethod("GET");
                    fileConnection.setConnectTimeout(4000);
                    fileConnection.setReadTimeout(4000);
                    fileConnection.setInstanceFollowRedirects(false);
                    fileConnection.setRequestProperty("User-Agent", "CYBERNEXUS-Authorized-Security-Review/1.0");
                    try {
                        int status = fileConnection.getResponseCode();
                        report.append(path).append(" -> HTTP ").append(status);
                        if (status == 200) {
                            java.io.InputStream input = fileConnection.getInputStream();
                            byte[] buffer = new byte[1024];
                            int total = 0, read;
                            while (total < 4096 && (read=input.read(buffer,0,Math.min(buffer.length,4096-total)))>0) total += read;
                            input.close();
                            report.append(", readable response ").append(total).append(" bytes");
                        }
                        report.append("\\n");
                    } catch (Exception fileError) {
                        report.append(path).append(" -> not retrieved (").append(fileError.getClass().getSimpleName()).append(")\\n");
                    } finally {
                        fileConnection.disconnect();
                    }
                }
                completed++;
            } catch (Exception hostError) {
                report.append("HOST CHECK FAILED: ").append(hostError.getClass().getSimpleName())
                        .append(": ").append(hostError.getMessage()==null?"no detail":hostError.getMessage()).append("\\n");
            }
        }
        report.append("\\n==================================================\\n");
        report.append("HOSTS COMPLETED: ").append(completed).append(" / ").append(approvedHosts.size()).append("\\n");
        report.append("NOT AUTOMATED: Login/MFA, password reset, session lifecycle, role and object authorisation, business logic, authenticated API tests, injection/XSS validation, file-upload tests and exploit validation. These require approved test accounts, human-led test cases and a separately verified safe test workflow.\\n");
        report.append("LIMITATIONS: Missing headers are review items, not automatically confirmed vulnerabilities. A reachable endpoint or public file is not itself a vulnerability. No crawling or endpoint brute force was performed.\\n");
        report.append("SAFETY: No credentials, form submissions, exploit payloads, fuzzing, destructive actions, denial-of-service tests or third-party host discovery. Redirects were not followed.\\n");
        report.append("STATUS: READ-ONLY BASELINE COMPLETED");
        return report.toString();
    }
}
