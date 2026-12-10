import { describe, expect, it } from 'vitest'
import { TAILLE_MAX, verifierFichiers } from './SectionPieces'

const fichier = (nom: string, type: string, taille: number) => new File([new Uint8Array(taille)], nom, { type })

describe('Vérification des pièces avant envoi', () => {
  it('accepte PDF, PNG et JPEG jusqu’à 5 Mo', () => {
    expect(verifierFichiers([fichier('titre.pdf', 'application/pdf', 1000), fichier('photo.jpg', 'image/jpeg', TAILLE_MAX)])).toBeNull()
  })

  it('refuse les autres formats, les fichiers trop lourds et les fichiers vides', () => {
    expect(verifierFichiers([fichier('macro.docm', 'application/vnd.ms-word', 10)])).toContain('seuls les fichiers PDF, PNG et JPEG')
    expect(verifierFichiers([fichier('scan.pdf', 'application/pdf', TAILLE_MAX + 1)])).toContain('dépasse 5 Mo')
    expect(verifierFichiers([fichier('vide.png', 'image/png', 0)])).toContain('est vide')
  })
})
