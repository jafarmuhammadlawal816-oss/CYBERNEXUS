/*
 * CYBERNEXUS Threat Intelligence route for the existing Cloudflare Worker.
 *
 * Integration:
 * 1) Add this file's helper functions to the existing Worker source.
 * 2) In fetch(), after OPTIONS handling and before the /chat fallback, add:
 *    if (request.method === "POST" && url.pathname === "/threat-intel") {
 *      return handleThreatIntel(request, env);
 *    }
 * 3) Add Cloudflare secrets: VT_API_KEY, ABUSEIPDB_API_KEY, URLHAUS_AUTH_KEY.
 * 4) Never put provider keys in the Android app.
 *
 * VirusTotal API queries can disclose submitted/looked-up indicators to its
 * shared dataset. Do not query private, confidential, or personal URLs.
 */

function threatJson(data, status) {
  return new Response(JSON.stringify(data), {
    status: status || 200,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type",
      "Cache-Control": "no-store"
    }
  });
}

function threatIsIp(value) {
  // Conservative IPv4 check; IPv6 is accepted by URL parser and net checks below.
  if (/^\\d{1,3}(\\.\\d{1,3}){3}$/.test(value)) {
    return value.split(".").every(function (part) {
      return Number(part) >= 0 && Number(part) <= 255;
    });
  }
  return value.indexOf(":") >= 0 && /^[0-9a-fA-F:]+$/.test(value);
}

function threatNormaliseIndicator(input) {
  var value = String(input || "").trim();
  if (!value || value.length > 2048) throw new Error("Enter an indicator of 1 to 2,048 characters.");
  if (/^[a-z]+:\/\//i.test(value)) {
    var parsed = new URL(value);
    if (parsed.protocol !== "http:" && parsed.protocol !== "https:") {
      throw new Error("Only HTTP and HTTPS URLs are supported.");
    }
    if (parsed.username || parsed.password) throw new Error("URLs containing embedded credentials are not accepted.");
    return { type: "url", value: parsed.toString(), host: parsed.hostname.toLowerCase() };
  }
  if (threatIsIp(value)) return { type: "ip", value: value, host: value };
  if (value.indexOf("/") >= 0 || value.indexOf("@") >= 0 || /\\s/.test(value)) {
    throw new Error("Enter a public URL, domain name, or IP address.");
  }
  var hostUrl = new URL("https://" + value);
  var host = hostUrl.hostname.toLowerCase();
  if (!host || host.indexOf(".") < 0 || host.length > 253) {
    throw new Error("Enter a valid public domain name or IP address.");
  }
  return { type: "domain", value: host, host: host };
}

async function threatReadJson(response) {
  var text = await response.text();
  var data = {};
  try { data = text ? JSON.parse(text) : {}; } catch (_) {}
  if (!response.ok) {
    var message = data.error && data.error.message
      ? data.error.message
      : data.message || ("Provider returned HTTP " + response.status);
    throw new Error(message);
  }
  return data;
}

async function threatVirusTotal(indicator, env) {
  if (!env.VT_API_KEY) return {
    name: "VirusTotal",
    status: "not_configured",
    summary: "VT_API_KEY is not configured."
  };

  var endpoint;
  if (indicator.type === "ip") {
    endpoint = "https://www.virustotal.com/api/v3/ip_addresses/" + encodeURIComponent(indicator.value);
  } else if (indicator.type === "domain") {
    endpoint = "https://www.virustotal.com/api/v3/domains/" + encodeURIComponent(indicator.value);
  } else {
    var encoded = btoa(unescape(encodeURIComponent(indicator.value)))
      .replace(/\\+/g, "-").replace(/\\//g, "_").replace(/=+$/g, "");
    endpoint = "https://www.virustotal.com/api/v3/urls/" + encoded;
  }

  try {
    var response = await fetch(endpoint, {
      headers: { "x-apikey": env.VT_API_KEY, "Accept": "application/json" }
    });
    var data = await threatReadJson(response);
    var attrs = data.data && data.data.attributes ? data.data.attributes : {};
    var stats = attrs.last_analysis_stats || {};
    var malicious = Number(stats.malicious || 0);
    var suspicious = Number(stats.suspicious || 0);
    var harmless = Number(stats.harmless || 0);
    var undetected = Number(stats.undetected || 0);
    return {
      name: "VirusTotal",
      status: "ok",
      malicious: malicious,
      suspicious: suspicious,
      harmless: harmless,
      undetected: undetected,
      summary: malicious + " malicious, " + suspicious + " suspicious, " +
        harmless + " harmless, " + undetected + " undetected detections."
    };
  } catch (error) {
    return { name: "VirusTotal", status: "error", summary: String(error.message || error).slice(0, 240) };
  }
}

async function threatAbuseIpdb(indicator, env) {
  if (indicator.type !== "ip") return {
    name: "AbuseIPDB",
    status: "not_applicable",
    summary: "AbuseIPDB checks IP addresses; this indicator is not an IP."
  };
  if (!env.ABUSEIPDB_API_KEY) return {
    name: "AbuseIPDB",
    status: "not_configured",
    summary: "ABUSEIPDB_API_KEY is not configured."
  };

  try {
    var endpoint = "https://api.abuseipdb.com/api/v2/check?ipAddress=" +
      encodeURIComponent(indicator.value) + "&maxAgeInDays=90";
    var response = await fetch(endpoint, {
      headers: { "Key": env.ABUSEIPDB_API_KEY, "Accept": "application/json" }
    });
    var data = await threatReadJson(response);
    var result = data.data || {};
    var score = Number(result.abuseConfidenceScore || 0);
    return {
      name: "AbuseIPDB",
      status: "ok",
      abuseConfidenceScore: score,
      totalReports: Number(result.totalReports || 0),
      countryCode: result.countryCode || "",
      summary: "Abuse confidence " + score + "/100; " +
        Number(result.totalReports || 0) + " reports in the last 90 days."
    };
  } catch (error) {
    return { name: "AbuseIPDB", status: "error", summary: String(error.message || error).slice(0, 240) };
  }
}

async function threatUrlhaus(indicator, env) {
  if (indicator.type !== "url") return {
    name: "URLhaus",
    status: "not_applicable",
    summary: "URLhaus lookup requires a complete URL."
  };
  if (!env.URLHAUS_AUTH_KEY) return {
    name: "URLhaus",
    status: "not_configured",
    summary: "URLHAUS_AUTH_KEY is not configured."
  };

  try {
    var form = new URLSearchParams();
    form.set("url", indicator.value);
    var response = await fetch("https://urlhaus-api.abuse.ch/v1/url/", {
      method: "POST",
      headers: {
        "Auth-Key": env.URLHAUS_AUTH_KEY,
        "Content-Type": "application/x-www-form-urlencoded"
      },
      body: form.toString()
    });
    var data = await threatReadJson(response);
    var known = data.query_status === "ok";
    return {
      name: "URLhaus",
      status: "ok",
      listed: known,
      threat: data.threat || "",
      urlStatus: data.url_status || "",
      tags: Array.isArray(data.tags) ? data.tags.slice(0, 8) : [],
      summary: known
        ? "URL is listed by URLhaus" + (data.threat ? " as " + data.threat : "") + "."
        : "No matching URL record returned (" + String(data.query_status || "unknown") + ")."
    };
  } catch (error) {
    return { name: "URLhaus", status: "error", summary: String(error.message || error).slice(0, 240) };
  }
}

async function handleThreatIntel(request, env) {
  if (request.method !== "POST") return threatJson({ error: "Use POST /threat-intel." }, 405);

  var body;
  try { body = await request.json(); }
  catch (_) { return threatJson({ error: "Request body must be valid JSON." }, 400); }

  var indicator;
  try { indicator = threatNormaliseIndicator(body && body.indicator); }
  catch (error) { return threatJson({ error: error.message }, 400); }

  // Provider failures are reported individually; one unavailable provider
  // does not prevent results from the other providers.
  var results = await Promise.all([
    threatVirusTotal(indicator, env),
    threatAbuseIpdb(indicator, env),
    threatUrlhaus(indicator, env)
  ]);

  var available = results.filter(function (item) { return item.status === "ok"; }).length;
  var configured = results.filter(function (item) { return item.status !== "not_configured" && item.status !== "not_applicable"; }).length;

  return threatJson({
    status: available > 0 ? "LOOKUP COMPLETE" : "NO PROVIDER RESULTS",
    indicator: indicator.value,
    indicatorType: indicator.type,
    providers: results,
    providersResponded: available,
    providersApplicable: configured,
    disclaimer: "A missing or clean result is not proof that an indicator is safe. Provider coverage depends on API access and reputation data."
  });
}
