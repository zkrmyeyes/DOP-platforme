package ma.ensa.dop.apigateway.config;

import org.springframework.http.server.reactive.ServerHttpRequest;

import java.net.InetSocketAddress;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * S67 - Adresse IP du client vue par la gateway. Derrière le frontend (nginx), le client réel est dans
 * l'en-tête X-Real-IP posé par nginx ; cet en-tête n'est cru que si la connexion vient d'un proxy de
 * confiance (par défaut : réseaux privés, donc le réseau Docker). En production, restreindre
 * dop.gateway.proxies-de-confiance à l'adresse du reverse proxy.
 */
public final class IpClient {
    public static final String ENTETE = "X-Real-IP";
    public static final String PROXIES_PAR_DEFAUT =
        "10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|192\\.168\\.\\d{1,3}\\.\\d{1,3}|172\\.(1[6-9]|2\\d|3[01])\\.\\d{1,3}\\.\\d{1,3}"
        + "|127\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|0:0:0:0:0:0:0:1|::1|f[cd][0-9a-f]{2}:.*";
    private static final Pattern IP_LITTERALE = Pattern.compile("[0-9a-fA-F:.]{2,45}");

    private final Pattern proxiesDeConfiance;

    public IpClient(String proxiesDeConfiance) {
        this.proxiesDeConfiance = Pattern.compile(proxiesDeConfiance);
    }

    /** IP du client, ou "unknown" si la connexion n'a pas d'adresse (tests). */
    public String resoudre(ServerHttpRequest requete) {
        String pair = Optional.ofNullable(requete.getRemoteAddress())
            .map(InetSocketAddress::getAddress).map(a -> a.getHostAddress()).orElse(null);
        if (pair == null) return "unknown";
        String annoncee = requete.getHeaders().getFirst(ENTETE);
        if (annoncee != null && proxiesDeConfiance.matcher(pair).matches()) {
            String ip = annoncee.trim();
            if (IP_LITTERALE.matcher(ip).matches()) return ip;
        }
        return pair;
    }
}
