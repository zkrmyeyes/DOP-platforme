package ma.ensa.dop.audit.web;

import jakarta.servlet.http.HttpServletRequest;

import java.util.regex.Pattern;

/**
 * S67 - IP d'origine : l'en-tête X-Real-IP posé par la gateway n'est cru que s'il vient du réseau interne
 * (mêmes règles que ResolveurIpClient de dop-commons, dont audit-service ne dépend pas).
 */
public final class IpClient {
    private static final Pattern PROXIES = Pattern.compile(
        "10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|192\\.168\\.\\d{1,3}\\.\\d{1,3}|172\\.(1[6-9]|2\\d|3[01])\\.\\d{1,3}\\.\\d{1,3}"
        + "|127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|0:0:0:0:0:0:0:1|::1|f[cd][0-9a-f]{2}:.*");
    private static final Pattern IP_LITTERALE = Pattern.compile("[0-9a-fA-F:.]{2,45}");

    private IpClient() { }

    public static String resoudre(HttpServletRequest requete) {
        String pair = requete.getRemoteAddr();
        String annoncee = requete.getHeader("X-Real-IP");
        if (annoncee != null && pair != null && PROXIES.matcher(pair).matches() && IP_LITTERALE.matcher(annoncee.trim()).matches())
            return annoncee.trim();
        return pair;
    }
}
