package ma.ensa.dop.declaration;

import ma.ensa.dop.declaration.client.AssujettisClient;
import ma.ensa.dop.declaration.client.Habilitation;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Outil de test (S70) : par défaut, l'agent figure sur une liste validée (Cour régionale de Rabat). */
final class AgentHabilite {
    static final Habilitation VALIDE = new Habilitation(true, true, "FONCTIONNAIRE_ETAT", "CRC_RABAT");

    private AgentHabilite() { }

    static void parDefaut(AssujettisClient assujettis) {
        when(assujettis.verifier(any(), any())).thenReturn(VALIDE);
    }
}
