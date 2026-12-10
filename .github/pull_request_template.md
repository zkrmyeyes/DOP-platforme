## Ticket
DODP-XX

## Description

## Checklist securite
- [ ] Aucun secret dans le code ou l'historique (gitleaks vert)
- [ ] Tests ajoutes/mis a jour, `mvn verify` vert
- [ ] Pas de nouvelle dependance avec CVE critique (SCA vert)
- [ ] Dockerfile : utilisateur non-root, tag d'image explicite
- [ ] Endpoints proteges (JWT + roles) si ajoutes

## Quality gates (S55)
- [ ] Pipeline verte : les 13 verifications exigees (README, « Regles de contribution et quality gates »)
- [ ] Vers `main` : au moins 1 relecture approuvee par une autre personne, discussions resolues
- [ ] Aucune regle affaiblie sans justification relue (`.zap/rules.tsv`, suppressions Dependency-Check, politiques Conftest)
