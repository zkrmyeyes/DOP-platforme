package ma.ensa.dop.commons.journal;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ResolveurIpClientTest {
    private final ResolveurIpClient ips = new ResolveurIpClient(ResolveurIpClient.PROXIES_PAR_DEFAUT);

    private static MockHttpServletRequest requete(String pair, String entete) {
        MockHttpServletRequest r = new MockHttpServletRequest();
        r.setRemoteAddr(pair);
        if (entete != null) r.addHeader(ResolveurIpClient.ENTETE, entete);
        return r;
    }

    @Test void the_client_ip_announced_by_the_gateway_on_the_internal_network_is_used() {
        assertThat(ips.resoudre(requete("172.18.0.12", "203.0.113.7"))).isEqualTo("203.0.113.7");
        assertThat(ips.resoudre(requete("10.0.3.4", "2001:db8::1"))).isEqualTo("2001:db8::1");
    }

    @Test void a_header_sent_by_an_external_client_is_ignored() {
        assertThat(ips.resoudre(requete("203.0.113.9", "1.2.3.4"))).isEqualTo("203.0.113.9");
    }

    @Test void without_header_the_peer_address_is_used() {
        assertThat(ips.resoudre(requete("192.168.1.20", null))).isEqualTo("192.168.1.20");
    }

    @Test void a_malformed_header_is_ignored() {
        assertThat(ips.resoudre(requete("172.18.0.12", "<script>"))).isEqualTo("172.18.0.12");
        assertThat(ips.resoudre(requete("172.18.0.12", "1.2.3.4, 5.6.7.8"))).isEqualTo("172.18.0.12");
    }
}
