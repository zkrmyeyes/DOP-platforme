package ma.ensa.dop.commons.journal;

import jakarta.servlet.http.HttpServletRequest;

import java.util.regex.Pattern;

/**
 * S67 - Adresse IP d'origine d'une requête. La gateway transmet l'IP du client dans l'en-tête X-Real-IP ;
 * l'en-tête n'est cru que s'il arrive d'un proxy de confiance (par défaut les réseaux privés, donc le
 * réseau Docker interne) : un client ne peut pas l'imposer en appelant directement un service.
 */
public class ResolveurIpClient {
    public static final String ENTETE = "X-Real-IP";
    /** Réseaux privés et boucle locale (IPv4 et IPv6), comme les "internalProxies" de Tomcat. */
    public static final String PROXIES_PAR_DEFAUT =
        "10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|192\\.168\\.\\d{1,3}\\.\\d{1,3}|172\\.(1[6-9]|2\\d|3[01])\\.\\d{1,3}\\.\\d{1,3}"
        + "|127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|0:0:0:0:0:0:0:1|::1|f[cd][0-9a-f]{2}:.*";
    private static final Pattern IP_LITTERALE = Pattern.compile("[0-9a-fA-F:.]{2,45}");

    private final Pattern proxiesDeConfiance;

    public ResolveurIpClient(String proxiesDeConfiance) {
        this.proxiesDeConfiance = Pattern.compile(proxiesDeConfiance);
    }

    public String resoudre(HttpServletRequest requete) {
        String pair = requete.getRemoteAddr();
        String annoncee = requete.getHeader(ENTETE);
        if (annoncee != null && pair != null && proxiesDeConfiance.matcher(pair).matches()) {
            String ip = annoncee.trim();
            if (IP_LITTERALE.matcher(ip).matches()) return ip;
        }
        return pair;
    }
}
