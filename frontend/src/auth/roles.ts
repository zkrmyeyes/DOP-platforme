import type { Role } from '../api/types'
import type { Cle } from '../i18n'

// Libellé de chaque rôle : clé du catalogue de traductions (S85), traduite à l'affichage.
export const ROLE_LABELS: Record<Role, Cle> = {
  DECLARANT: 'libelles.role.DECLARANT',
  MAGISTRAT: 'libelles.role.MAGISTRAT',
  AUTORITE_TUTELLE: 'libelles.role.AUTORITE_TUTELLE',
  ADMIN: 'libelles.role.ADMIN',
}
