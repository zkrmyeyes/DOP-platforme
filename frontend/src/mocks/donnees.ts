// S83 - Données fictives des maquettes d'API. Aucune personne réelle : CIN au préfixe « ZZ » (aucune CIN réelle ne
// commence ainsi), courriels du domaine réservé dop-demo.test (RFC 6761 : aucun message ne peut partir vers une vraie
// boîte), organismes de démonstration. Mêmes conventions que le jeu de données du backend (S63).
// Les échéances, statuts et indicateurs suivent les règles d'assujettis-service : déclaration dans les 3 mois de
// l'entrée en fonction, « proche » à 30 jours ou moins, renouvellement fin février 3 ans après.
import type {
  AssujettiResponse,
  AuditEventResponse,
  Categorie,
  Conformite,
  ConformiteResponse,
  DeclarationResponse,
  DossierResume,
  ImportResultResponse,
  LigneTableauDeBord,
  PageDossiers,
  Ressort,
  Role,
  StatutDossier,
  StatutEcheance,
  TableauDeBordResponse,
  TriDossiers,
  VerificationResponse,
} from '../api/types'

export const DOMAINE = 'dop-demo.test'
/** Mot de passe des comptes de démonstration : propre aux maquettes, le vrai auth-service ne le connaît pas. */
export const MOT_DE_PASSE_DEMO = 'Maquette-2026'

export interface CompteMaquette {
  id: number
  email: string
  motDePasse: string
  role: Role
  ressort: Ressort | null
}

export const COMPTES_DE_DEMONSTRATION: readonly CompteMaquette[] = [
  { id: 1, email: `declarant@${DOMAINE}`, motDePasse: MOT_DE_PASSE_DEMO, role: 'DECLARANT', ressort: null },
  { id: 2, email: `tutelle@${DOMAINE}`, motDePasse: MOT_DE_PASSE_DEMO, role: 'AUTORITE_TUTELLE', ressort: null },
  { id: 3, email: `magistrat@${DOMAINE}`, motDePasse: MOT_DE_PASSE_DEMO, role: 'MAGISTRAT', ressort: 'CRC_RABAT' },
  { id: 4, email: `admin@${DOMAINE}`, motDePasse: MOT_DE_PASSE_DEMO, role: 'ADMIN', ressort: null },
]

export const LIBELLES_CATEGORIES: Record<Categorie, string> = {
  FONCTIONNAIRE_ETAT: "Fonctionnaire ou agent de l'État",
  AGENT_COLLECTIVITE_TERRITORIALE: "Agent d'une collectivité territoriale",
  AGENT_ETABLISSEMENT_PUBLIC: "Agent d'un établissement ou d'une entreprise publics",
  ELU_COLLECTIVITE_TERRITORIALE: "Élu d'un conseil de collectivité territoriale",
  ELU_CHAMBRE_PROFESSIONNELLE: "Élu d'une chambre professionnelle",
}

const LIBELLES_RESSORTS: Record<Ressort, string> = {
  COUR_DES_COMPTES: 'Cour des comptes',
  CRC_RABAT: 'Cour régionale des comptes de Rabat',
  CRC_CASABLANCA: 'Cour régionale des comptes de Casablanca',
  CRC_FES: 'Cour régionale des comptes de Fès',
  CRC_MARRAKECH: 'Cour régionale des comptes de Marrakech',
}

const LIBELLES_CONFORMITE: Record<Conformite, string> = {
  DEPOSEE: 'Déclaration déposée',
  EN_ATTENTE: 'En attente, dans le délai',
  EN_RETARD: 'Non déposée, délai dépassé',
}

const DELAI_DECLARATION_MOIS = 3
const SEUIL_PROCHE_JOURS = 30
const JOUR_MS = 86_400_000
const IMPORT_ID = 1

interface Fiche {
  prenom: string
  nom: string
  fonction: string
  organisme: string
  categorie: Categorie
  ressort: Ressort
  /** Entrée en fonction, en jours avant aujourd'hui. */
  entreeIlYA: number
  /** Dépôt de la déclaration, en jours après l'entrée en fonction ; null : pas encore déposée. */
  depotApres: number | null
  declarations: number
  misesEnDemeure: number
}

// Une fiche par situation à montrer : déposée, en attente (échéance lointaine ou proche), en retard.
const FICHES: readonly Fiche[] = [
  { prenom: 'Karim', nom: 'Alami', fonction: 'Chef de service', organisme: 'Ministère de démonstration 1',
    categorie: 'FONCTIONNAIRE_ETAT', ressort: 'COUR_DES_COMPTES', entreeIlYA: 200, depotApres: 40, declarations: 1,
    misesEnDemeure: 0 },
  { prenom: 'Salma', nom: 'Bennani', fonction: 'Directrice régionale', organisme: 'Direction régionale fictive 2',
    categorie: 'FONCTIONNAIRE_ETAT', ressort: 'CRC_RABAT', entreeIlYA: 75, depotApres: null, declarations: 0,
    misesEnDemeure: 0 },
  { prenom: 'Youssef', nom: 'Cherkaoui', fonction: 'Directeur administratif',
    organisme: 'Office public de démonstration 3', categorie: 'AGENT_ETABLISSEMENT_PUBLIC', ressort: 'CRC_CASABLANCA',
    entreeIlYA: 150, depotApres: null, declarations: 0, misesEnDemeure: 1 },
  { prenom: 'Nadia', nom: 'Daoudi', fonction: 'Directrice des services', organisme: 'Commune de Démo-Ville 4',
    categorie: 'AGENT_COLLECTIVITE_TERRITORIALE', ressort: 'CRC_FES', entreeIlYA: 10, depotApres: null,
    declarations: 0, misesEnDemeure: 0 },
  { prenom: 'Omar', nom: 'El Fassi', fonction: 'Président de conseil', organisme: 'Conseil provincial fictif 5',
    categorie: 'ELU_COLLECTIVITE_TERRITORIALE', ressort: 'CRC_MARRAKECH', entreeIlYA: 120, depotApres: 85,
    declarations: 1, misesEnDemeure: 0 },
  { prenom: 'Hind', nom: 'Filali', fonction: 'Membre élue', organisme: 'Chambre de commerce de démonstration 6',
    categorie: 'ELU_CHAMBRE_PROFESSIONNELLE', ressort: 'CRC_RABAT', entreeIlYA: 95, depotApres: null,
    declarations: 0, misesEnDemeure: 0 },
  { prenom: 'Mehdi', nom: 'Guerraoui', fonction: 'Inspecteur', organisme: 'Ministère de démonstration 7',
    categorie: 'FONCTIONNAIRE_ETAT', ressort: 'CRC_RABAT', entreeIlYA: 400, depotApres: 30, declarations: 2,
    misesEnDemeure: 0 },
  { prenom: 'Leila', nom: 'Hajji', fonction: 'Responsable des achats', organisme: 'Agence fictive 8',
    categorie: 'AGENT_ETABLISSEMENT_PUBLIC', ressort: 'COUR_DES_COMPTES', entreeIlYA: 70, depotApres: null,
    declarations: 0, misesEnDemeure: 0 },
]

/** Date du jour à minuit UTC, comme les dates (LocalDate) de l'API. */
function jour(date: Date): Date {
  return new Date(Date.UTC(date.getUTCFullYear(), date.getUTCMonth(), date.getUTCDate()))
}

function iso(date: Date): string {
  return date.toISOString().slice(0, 10)
}

function plusMois(date: Date, mois: number): Date {
  const d = new Date(date)
  const jourDuMois = d.getUTCDate()
  d.setUTCDate(1)
  d.setUTCMonth(d.getUTCMonth() + mois)
  const dernier = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth() + 1, 0)).getUTCDate()
  d.setUTCDate(Math.min(jourDuMois, dernier))   // comme LocalDate.plusMonths : 31 janvier + 1 mois = 28/29 février
  return d
}

function courriel(prenom: string, nom: string): string {
  const ascii = (s: string) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^a-z]+/g, '-')
  return `${ascii(prenom)}.${ascii(nom)}@${DOMAINE}`
}

/** Liste des assujettis telle que la renvoie GET /assujettis, calculée pour la date donnée. */
export function assujettis(aujourdHui = new Date()): AssujettiResponse[] {
  const today = jour(aujourdHui)
  const importeLe = new Date(today.getTime() - 5 * JOUR_MS + 9 * 3_600_000)
  return FICHES.map((f, i) => {
    const entree = new Date(today.getTime() - f.entreeIlYA * JOUR_MS)
    const echeance = plusMois(entree, DELAI_DECLARATION_MOIS)
    const joursRestants = Math.round((echeance.getTime() - today.getTime()) / JOUR_MS)
    const statutEcheance: StatutEcheance =
      joursRestants < 0 ? 'DEPASSEE' : joursRestants <= SEUIL_PROCHE_JOURS ? 'PROCHE' : 'A_VENIR'
    const depot = f.depotApres === null ? null : new Date(entree.getTime() + f.depotApres * JOUR_MS + 10 * 3_600_000)
    const conformite: Conformite = depot ? 'DEPOSEE' : joursRestants < 0 ? 'EN_RETARD' : 'EN_ATTENTE'
    return {
      id: i + 1,
      cin: `ZZ${String(100001 + i)}`,
      nom: f.nom.toUpperCase(),
      prenom: f.prenom,
      email: courriel(f.prenom, f.nom),
      fonction: f.fonction,
      organisme: f.organisme,
      dateEntreeFonction: iso(entree),
      categorie: f.categorie,
      libelleCategorie: LIBELLES_CATEGORIES[f.categorie],
      ressort: f.ressort,
      echeanceDeclaration: iso(echeance),
      echeanceRenouvellement: iso(new Date(Date.UTC(echeance.getUTCFullYear() + 3, 2, 0))),
      statutEcheance,
      joursRestants,
      importId: IMPORT_ID,
      statutListe: 'VALIDEE',
      importedAt: importeLe.toISOString(),
      importedBy: `tutelle@${DOMAINE}`,
      categorieModifieeLe: null,
      categorieModifieePar: null,
      conformite,
      libelleConformite: LIBELLES_CONFORMITE[conformite],
      dernierDepotLe: depot ? depot.toISOString() : null,
      dernierNumeroDepot: depot ? `DOP-${depot.getUTCFullYear()}-${String(40 + i).padStart(6, '0')}` : null,
    }
  })
}

/** Historique des listes importées (GET /assujettis/imports) : une liste validée. */
export function imports(aujourdHui = new Date()): ImportResultResponse[] {
  const liste = assujettis(aujourdHui)
  const importeLe = liste[0].importedAt
  return [{
    importId: IMPORT_ID,
    source: 'CSV:liste-assujettis-demo.csv',
    importedAt: importeLe,
    importedBy: `tutelle@${DOMAINE}`,
    totalLignes: liste.length,
    crees: liste.length,
    misAJour: 0,
    statut: 'VALIDEE',
    valideeLe: new Date(new Date(importeLe).getTime() + 3_600_000).toISOString(),
    valideePar: `tutelle@${DOMAINE}`,
  }]
}

function taux(deposees: number, total: number): number {
  return total === 0 ? 100 : Math.round((100 * deposees) / total)
}

/** Indicateur de conformité de l'autorité de tutelle (GET /assujettis/conformite). */
export function conformite(aujourdHui = new Date()): ConformiteResponse {
  const liste = assujettis(aujourdHui)
  const compter = (c: Conformite) => liste.filter((a) => a.conformite === c).length
  const deposees = compter('DEPOSEE')
  return { total: liste.length, deposees, enAttente: compter('EN_ATTENTE'), enRetard: compter('EN_RETARD'),
    tauxDepot: taux(deposees, liste.length) }
}

/** Tableau de bord (GET /assujettis/tableau-de-bord) : toute la liste, ou la juridiction d'un magistrat. */
export function tableauDeBord(ressort: Ressort | null, aujourdHui = new Date()): TableauDeBordResponse {
  const fiches = new Map(assujettis(aujourdHui).map((a, i) => [a, FICHES[i]] as const))
  const perimetre = [...fiches.keys()].filter((a) => ressort === null || a.ressort === ressort)
  const ligne = (categorie: Categorie | null, libelle: string, liste: AssujettiResponse[]): LigneTableauDeBord => {
    const deposees = liste.filter((a) => a.conformite === 'DEPOSEE').length
    return {
      categorie,
      libelle,
      assujettis: liste.length,
      deposees,
      enAttente: liste.filter((a) => a.conformite === 'EN_ATTENTE').length,
      defaillants: liste.filter((a) => a.conformite === 'EN_RETARD').length,
      tauxDepot: taux(deposees, liste.length),
      declarations: liste.reduce((n, a) => n + (fiches.get(a)?.declarations ?? 0), 0),
      misesEnDemeure: liste.reduce((n, a) => n + (fiches.get(a)?.misesEnDemeure ?? 0), 0),
    }
  }
  const categories = Object.keys(LIBELLES_CATEGORIES) as Categorie[]
  return {
    ressort,
    libelleRessort: ressort ? LIBELLES_RESSORTS[ressort] : null,
    global: ligne(null, 'Ensemble', perimetre),
    parCategorie: categories.map((c) => ligne(c, LIBELLES_CATEGORIES[c], perimetre.filter((a) => a.categorie === c))),
  }
}

// ----- S85 : espaces de chaque rôle, pour les montrer (et les auditer) sans backend -----

/** Situation du déclarant de démonstration (GET /assujettis/me/verification). */
export function verificationDeclarant(aujourdHui = new Date()): VerificationResponse {
  const today = jour(aujourdHui)
  const echeance = new Date(today.getTime() + 20 * JOUR_MS)
  return {
    assujetti: true,
    accesFormulaire: true,
    depotAutorise: true,
    echeanceDeclaration: iso(echeance),
    echeanceRenouvellement: iso(new Date(Date.UTC(echeance.getUTCFullYear() + 3, 2, 0))),
    statutEcheance: 'PROCHE',
    categorie: 'FONCTIONNAIRE_ETAT',
    ressort: 'CRC_RABAT',
  }
}

/** Déclarations du déclarant de démonstration (GET /declarations) : une déposée, un brouillon. */
export function declarations(aujourdHui = new Date()): DeclarationResponse[] {
  const today = jour(aujourdHui)
  const il_y_a = (jours: number, heure = 10) => new Date(today.getTime() - jours * JOUR_MS + heure * 3_600_000).toISOString()
  const annee = today.getUTCFullYear()
  const commun = { observations: null, dateCessation: null, categorieAssujetti: 'FONCTIONNAIRE_ETAT', ressort: 'CRC_RABAT' }
  return [
    { ...commun, id: 41, type: 'INITIALE', statut: 'SOUMISE', anneeReference: annee - 1, createdAt: il_y_a(60),
      derniereSauvegarde: il_y_a(45), version: 4, soumiseLe: il_y_a(45, 11), numeroDepot: `DOP-${annee}-000041`,
      echeanceDepot: iso(new Date(today.getTime() - 30 * JOUR_MS)), horsDelai: false, preRemplieDepuis: null },
    { ...commun, id: 57, type: 'RENOUVELLEMENT', statut: 'BROUILLON', anneeReference: annee, createdAt: il_y_a(3),
      derniereSauvegarde: il_y_a(1), version: 2, soumiseLe: null, numeroDepot: null,
      echeanceDepot: iso(new Date(today.getTime() + 20 * JOUR_MS)), horsDelai: null, preRemplieDepuis: 41 },
  ]
}

const LIBELLES_STATUTS_DOSSIER: Record<StatutDossier, string> = {
  OUVERT: 'Ouvert',
  EN_EXAMEN: 'En examen',
  OBSERVATION_EMISE: 'Observation émise, en attente de réponse',
  REPONSE_RECUE: 'Réponse reçue',
  MISE_EN_DEMEURE: 'Mise en demeure',
  TRANSMIS_PARQUET: 'Transmis au parquet',
  CLOTURE: 'Clôturé',
}

/**
 * Dossiers de suivi d'un ressort (GET /workflow/dossiers), filtrables par statut, du plus récent au plus ancien ou par
 * score de risque décroissant (S35 : sans score à la fin).
 */
export function dossiers(ressort: Ressort, statut: StatutDossier | null, aujourdHui = new Date(), tri: TriDossiers = 'depot'): PageDossiers {
  const today = jour(aujourdHui)
  const annee = today.getUTCFullYear()
  const le = (jours: number) => new Date(today.getTime() - jours * JOUR_MS + 9 * 3_600_000).toISOString()
  const tous: DossierResume[] = (
    [
      // S32 : écarts du rapprochement à examiner, S35 : score de risque (null : rapprochement en cours)
      [101, 'BENNANI', 'salma.bennani', 'EN_EXAMEN', 12, 2, 78, 'ELEVE'],
      [102, 'FILALI', 'hind.filali', 'OBSERVATION_EMISE', 30, 0, 9, 'FAIBLE'],
      [103, 'GUERRAOUI', 'mehdi.guerraoui', 'OUVERT', 2, null, null, null],
    ] as const
  ).map(([id, , courriel, s, jours, ecarts, score, niveau]) => ({
    id,
    declarationId: id - 40,
    numeroDepot: `DOP-${annee}-${String(id - 40).padStart(6, '0')}`,
    typeDeclaration: 'INITIALE',
    anneeReference: annee - 1,
    declarantEmail: `${courriel}@${DOMAINE}`,
    categorieAssujetti: 'FONCTIONNAIRE_ETAT',
    ressort,
    statut: s,
    libelleStatut: LIBELLES_STATUTS_DOSSIER[s],
    soumiseLe: le(jours + 1),
    ouvertLe: le(jours),
    ecartsAExaminer: ecarts,
    scoreRisque: score,
    niveauRisque: niveau,
  }))
  const filtres = statut ? tous.filter((d) => d.statut === statut) : tous
  const liste = tri === 'risque' ? [...filtres].sort((a, b) => (b.scoreRisque ?? -1) - (a.scoreRisque ?? -1)) : filtres
  return { dossiers: liste, page: 0, taille: 20, total: liste.length }
}

/** Journal d'audit (GET /audit/events) : événements chaînés par empreinte, du plus récent au plus ancien. */
export function journal(aujourdHui = new Date()): AuditEventResponse[] {
  const today = jour(aujourdHui)
  const empreinte = (graine: number) =>
    Array.from({ length: 8 }, (_, i) => ((graine * 2_654_435_761 + i * 40_503) >>> 0).toString(16).padStart(8, '0')).join('')
  const evenements = [
    [`tutelle@${DOMAINE}`, 'AUTORITE_TUTELLE', 'LOGIN', null, 'auth-service'],
    [`tutelle@${DOMAINE}`, 'AUTORITE_TUTELLE', 'LISTE_VALIDEE', 'liste:1', 'assujettis-service'],
    [`declarant@${DOMAINE}`, 'DECLARANT', 'LOGIN', null, 'auth-service'],
    [`declarant@${DOMAINE}`, 'DECLARANT', 'DECLARATION_SOUMISE', 'declaration:41', 'declaration-service'],
    [`magistrat@${DOMAINE}`, 'MAGISTRAT', 'CONSULTATION', 'declaration:41', 'declaration-service'],
    [`admin@${DOMAINE}`, 'ADMIN', 'ROLE_CHANGE', 'utilisateur:3', 'auth-service'],
  ] as const
  let precedent = '0'.repeat(64)
  const chaine = evenements.map(([actor, actorRole, action, resource, service], i) => {
    const hash = empreinte(i + 1)
    const e: AuditEventResponse = {
      sequence: i + 1,
      occurredAt: new Date(today.getTime() - (evenements.length - i) * 3_600_000).toISOString(),
      actor, actorRole, action, resource, outcome: 'SUCCES', sourceIp: '192.0.2.10', service, details: null,
      previousHash: precedent, hash,
    }
    precedent = hash
    return e
  })
  return chaine.reverse()
}
