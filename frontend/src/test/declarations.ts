import type { DeclarationResponse } from '../api/types'

/** Déclaration de test : brouillon initial vide, modifiable. */
export function brouillon(surcharges: Partial<DeclarationResponse> = {}): DeclarationResponse {
  return {
    id: 7,
    type: 'INITIALE',
    statut: 'BROUILLON',
    anneeReference: null,
    observations: null,
    createdAt: '2026-12-01T09:00:00Z',
    derniereSauvegarde: null,
    version: 0,
    soumiseLe: null,
    numeroDepot: null,
    dateCessation: null,
    echeanceDepot: null,
    horsDelai: null,
    preRemplieDepuis: null,
    categorieAssujetti: null,
    ressort: null,
    ...surcharges,
  }
}
