# Policy as Code - docker-compose.yml (NF-01/03 exposition, NF-04 secrets, NF-10 sante)
package compose

import rego.v1

# Seuls la gateway (API) et le frontend (interface) publient un port.
exposed_allowed := {"api-gateway", "frontend"}

deny contains msg if {
	some name, svc in input.services
	not name in exposed_allowed
	svc.ports
	msg := sprintf("Le service '%s' publie un port : seuls api-gateway et frontend sont exposes", [name])
}

# Chaque service doit avoir un healthcheck, sauf une tache ponctuelle (voir plus bas) : elle se termine.
deny contains msg if {
	some name, svc in input.services
	not svc.healthcheck
	not tache_ponctuelle(name)
	msg := sprintf("Le service '%s' n'a pas de healthcheck (NF-10)", [name])
}

# Tache ponctuelle (ex. tls-init, S57) : d'autres services attendent qu'elle se termine avec succes.
tache_ponctuelle(name) if {
	some autre in input.services
	autre.depends_on[name].condition == "service_completed_successfully"
}

# Une tache ponctuelle ne doit pas etre relancee en boucle une fois terminee.
deny contains msg if {
	some name, svc in input.services
	tache_ponctuelle(name)
	svc.restart in {"always", "unless-stopped", "on-failure"}
	msg := sprintf("La tache ponctuelle '%s' a restart: %s : elle doit s'arreter une fois terminee (restart: \"no\")", [name, svc.restart])
}

# S57 (NF-01) - Le reseau des services est isole (internal) : ni port publie, ni acces a Internet.
deny contains msg if {
	not input.networks["dop-net"].internal == true
	msg := "Le reseau dop-net doit etre isole (internal: true), voir docs/tls.md (S57)"
}

# S57 - Seuls la gateway et le frontend sont sur un reseau non isole ; les autres services n'ont que dop-net (ou aucun
# reseau, comme tls-init).
deny contains msg if {
	some name, svc in input.services
	not name in exposed_allowed
	some reseau in reseaux(svc)
	not input.networks[reseau].internal == true
	msg := sprintf("Le service '%s' est sur le reseau non isole '%s' : seuls api-gateway et frontend le sont (S57)", [name, reseau])
}

deny contains msg if {
	some name, svc in input.services
	not name in exposed_allowed
	not svc.networks
	not svc.network_mode == "none"
	msg := sprintf("Le service '%s' est sur le reseau par defaut, non isole : le rattacher a dop-net (S57)", [name])
}

reseaux(svc) := {r | some r in svc.networks} if is_array(svc.networks)

reseaux(svc) := {r | some r, _ in svc.networks} if is_object(svc.networks)

# Pas de tag latest.
deny contains msg if {
	some name, svc in input.services
	svc.image
	endswith(svc.image, ":latest")
	msg := sprintf("Le service '%s' utilise :latest", [name])
}

# Pas de secret en dur : toute variable sensible doit venir de ${...}.
deny contains msg if {
	some name, svc in input.services
	some key, val in svc.environment
	regex.match(`(?i)(password|secret|token|api_?key)`, key)
	is_string(val)
	not startswith(val, "${")
	msg := sprintf("Secret en clair dans '%s' (variable %s) : utiliser ${VAR} (NF-04)", [name, key])
}
