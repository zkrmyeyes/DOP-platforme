# ADR-0011 : contrôles bloquants et règles de branche (S55 / DODP-69)

- **Statut** : accepté
- **Contexte** : le projet manipule des données de patrimoine et vise une démarche DevSecOps. Une qualité ou une
  sécurité vérifiée « quand on y pense » se dégrade : il faut que chaque changement passe par les mêmes contrôles, et
  que ces contrôles bloquent la fusion au-delà d'un seuil écrit.
- **Décision** :
  - Tout changement passe par une pull request ; personne ne pousse directement sur `main` ni sur `develop`.
  - Treize vérifications sont exigées avant la fusion : compilation et tests (Java, Python, scripts, interface),
    SonarCloud, Dependency-Check, Trivy (dépendances, images, configuration), Gitleaks, actionlint, Conftest et la
    DAST (plateforme démarrée dans le runner, test de fumée, OWASP ZAP). Seuils et justifications : README et
    [ci-cd.md](../ci-cd.md).
  - Les règles de branche sont des *rulesets* GitHub versionnés (`.github/rulesets/`) et appliqués par
    `scripts/regles-github.py`. `main` exige en plus une relecture approuvée par une autre personne.
  - Une exception (CVE, règle ZAP, politique Conftest) passe par une PR relue, datée et justifiée dans un fichier
    versionné. Un test vérifie que les vérifications exigées sont exactement les jobs lancés sur les PR.
- **Alternatives écartées** :
  - *Contrôles en conseil seulement* : ils finissent ignorés.
  - *Règles réglées à la main dans l'interface GitHub* : non versionnées, donc non vérifiables ni rejouables.
- **Conséquences** : une PR est plus lente à fusionner (environ vingt minutes de CI). GitHub n'accepte les règles de
  branche que sur un dépôt public ou avec GitHub Pro : sur un dépôt privé gratuit, les fichiers sont prêts mais
  l'application est impossible. Les relectures croisées dépendent des membres de l'équipe ayant un droit d'écriture.
