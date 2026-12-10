import { fireEvent, render, screen } from '@testing-library/react'
import { describe, expect, it, vi } from 'vitest'
import {
  AccessibilityMenu,
  Alert,
  Breadcrumb,
  Button,
  ButtonLink,
  CheckboxField,
  CookieBanner,
  Field,
  Input,
  LanguageSwitch,
  Modal,
  SkipLink,
  Spinner,
  StatusBadge,
  Table,
} from '.'

// S84 : comportements du design system dont dépendent toutes les pages (accessibilité comprise, S85).

describe('design system', () => {
  it("un bouton n'envoie jamais un formulaire par accident ; un lien-bouton garde son texte", () => {
    const envoi = vi.fn((event: Event) => event.preventDefault())
    render(
      <form onSubmit={(event) => envoi(event.nativeEvent)}>
        <Button variant="danger" className="extra">
          Supprimer
        </Button>
        <Button type="submit">Envoyer</Button>
        <ButtonLink href="/aide" variant="secondary">
          Aide
        </ButtonLink>
      </form>,
    )

    const supprimer = screen.getByRole('button', { name: 'Supprimer' })
    expect(supprimer).toHaveAttribute('type', 'button')
    expect(supprimer.className).toBe('ds-btn ds-btn--danger extra')
    fireEvent.click(supprimer)
    expect(envoi).not.toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'Envoyer' }))
    expect(envoi).toHaveBeenCalledOnce()
    expect(screen.getByRole('link', { name: 'Aide' })).toHaveAttribute('href', '/aide')
  })

  it("un champ relie son libellé, son aide et son erreur au contrôle (lecteurs d'écran)", () => {
    const { rerender } = render(
      <Field label="Adresse e-mail" help="Celle de votre administration.">
        <Input name="email" />
      </Field>,
    )
    const champ = screen.getByLabelText('Adresse e-mail')
    expect(champ).toHaveAccessibleDescription('Celle de votre administration.')
    expect(champ).not.toHaveAttribute('aria-invalid')

    rerender(
      <Field label="Adresse e-mail" help="Celle de votre administration." error="Adresse invalide.">
        <Input name="email" />
      </Field>,
    )
    expect(champ).toHaveAttribute('aria-invalid', 'true')
    expect(champ).toHaveAccessibleDescription('Celle de votre administration. Adresse invalide.')
  })

  it("une case à cocher n'est jamais cochée d'office, son libellé la coche, son erreur lui est reliée", () => {
    render(<CheckboxField label="J'accepte les conditions" error="Acceptation requise." />)
    const caseACocher = screen.getByRole('checkbox', { name: "J'accepte les conditions" })
    expect(caseACocher).not.toBeChecked()
    fireEvent.click(screen.getByText("J'accepte les conditions"))
    expect(caseACocher).toBeChecked()
    expect(caseACocher).toHaveAccessibleDescription('Acceptation requise.')
    expect(caseACocher).toHaveAttribute('aria-invalid', 'true')
  })

  it('les erreurs et avertissements sont annoncés tout de suite, les informations poliment', () => {
    render(
      <>
        <Alert tone="danger" title="Envoi impossible">
          Réessayez.
        </Alert>
        <Alert tone="warning">Délai bientôt dépassé.</Alert>
        <Alert tone="success">Brouillon enregistré.</Alert>
        <Alert>Information.</Alert>
      </>,
    )
    expect(screen.getAllByRole('alert').map((a) => a.textContent)).toEqual(['Envoi impossibleRéessayez.', 'Délai bientôt dépassé.'])
    expect(screen.getAllByRole('status').map((a) => a.textContent)).toEqual(['Brouillon enregistré.', 'Information.'])
  })

  it('une fenêtre modale porte son titre comme nom, et prévient la page quand elle se ferme', () => {
    const fermer = vi.fn()
    const { rerender } = render(
      <Modal open onClose={fermer} title="Confirmer la suppression" footer={<Button>Confirmer</Button>}>
        Cette action est définitive.
      </Modal>,
    )
    const fenetre = screen.getByRole('dialog', { name: 'Confirmer la suppression' })
    expect(fenetre).toHaveAttribute('open')

    rerender(
      <Modal open={false} onClose={fermer} title="Confirmer la suppression">
        Cette action est définitive.
      </Modal>,
    )
    expect(fenetre).not.toHaveAttribute('open')
    expect(fermer).toHaveBeenCalledOnce()
  })

  it("le fil d'Ariane est un repère de navigation et désigne la page courante", () => {
    render(
      <Breadcrumb
        items={[{ label: 'Accueil', href: '/' }, { label: 'Mes déclarations', href: '/declarations' }, { label: 'Brouillon' }]}
      />,
    )
    const fil = screen.getByRole('navigation', { name: "Fil d'Ariane" })
    expect(fil.querySelectorAll('a')).toHaveLength(2)
    expect(screen.getByText('Brouillon')).toHaveAttribute('aria-current', 'page')
  })

  it("le lien d'évitement mène au contenu sans changer de page", () => {
    const allerAuContenu = vi.fn()
    render(
      <SkipLink href="/declarations" onActivate={allerAuContenu}>
        Aller au contenu
      </SkipLink>,
    )
    const lien = screen.getByRole('link', { name: 'Aller au contenu' })
    expect(fireEvent.click(lien)).toBe(false) // navigation annulée
    expect(allerAuContenu).toHaveBeenCalledOnce()
  })

  it("le chargement, les tableaux et les statuts se lisent sans les couleurs", () => {
    render(
      <>
        <Spinner label="Chargement des dossiers…" />
        <Table caption="Dossiers en cours">
          <tbody>
            <tr>
              <td>
                <StatusBadge tone="warning">Observation émise</StatusBadge>
              </td>
            </tr>
          </tbody>
        </Table>
      </>,
    )
    expect(screen.getByRole('status')).toHaveTextContent('Chargement des dossiers…')
    expect(screen.getByRole('table', { name: 'Dossiers en cours' })).toBeInTheDocument()
    expect(screen.getByText('Observation émise')).toHaveClass('ds-badge', 'ds-badge--warning')
  })

  it('le choix de la langue indique la langue active et la langue de chaque bouton', () => {
    const changer = vi.fn()
    render(<LanguageSwitch lang="fr" onChange={changer} />)
    const groupe = screen.getByRole('group', { name: 'Langue' })
    expect(groupe).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'FR' })).toHaveAttribute('aria-pressed', 'true')
    const arabe = screen.getByRole('button', { name: 'العربية' })
    expect(arabe).toHaveAttribute('aria-pressed', 'false')
    expect(arabe).toHaveAttribute('lang', 'ar')
    fireEvent.click(arabe)
    expect(changer).toHaveBeenCalledWith('ar')
  })

  it("le menu d'accessibilité s'ouvre au clavier et se referme avec Échap en rendant le focus", () => {
    const taille = vi.fn()
    const contraste = vi.fn()
    render(
      <AccessibilityMenu
        labels={{ title: 'Accessibilité', open: "Ouvrir le menu d'accessibilité", textSize: 'Taille du texte', contrast: 'Contraste élevé', reset: 'Réinitialiser', help: 'Aide' }}
        helpHref="/aide"
        size={100}
        contrast={false}
        onSizeChange={taille}
        onContrastChange={contraste}
        onReset={vi.fn()}
      />,
    )
    const bouton = screen.getByRole('button', { name: "Ouvrir le menu d'accessibilité" })
    expect(bouton).toHaveAttribute('aria-expanded', 'false')

    fireEvent.click(bouton)
    expect(bouton).toHaveAttribute('aria-expanded', 'true')
    const panneau = screen.getByRole('region', { name: 'Accessibilité' })
    expect(bouton).toHaveAttribute('aria-controls', panneau.id)
    expect(screen.getByRole('button', { name: 'Taille du texte 100 %' })).toHaveAttribute('aria-pressed', 'true')
    fireEvent.click(screen.getByRole('button', { name: 'Taille du texte 125 %' }))
    expect(taille).toHaveBeenCalledWith(125)
    fireEvent.click(screen.getByRole('checkbox', { name: 'Contraste élevé' }))
    expect(contraste).toHaveBeenCalledWith(true)

    fireEvent.keyDown(document, { key: 'Escape' })
    expect(screen.queryByRole('region', { name: 'Accessibilité' })).not.toBeInTheDocument()
    expect(bouton).toHaveFocus()
  })

  it('refuser les cookies est aussi simple et aussi visible que les accepter', () => {
    const accepter = vi.fn()
    const refuser = vi.fn()
    render(
      <CookieBanner
        labels={{ title: 'Cookies', text: 'Nous utilisons des cookies.', accept: 'Accepter', refuse: 'Refuser', more: 'En savoir plus' }}
        policyHref="/cookies"
        onAccept={accepter}
        onRefuse={refuser}
      />,
    )
    const boutonRefuser = screen.getByRole('button', { name: 'Refuser' })
    const boutonAccepter = screen.getByRole('button', { name: 'Accepter' })
    expect(boutonRefuser.className).toBe(boutonAccepter.className)
    fireEvent.click(boutonRefuser)
    expect(refuser).toHaveBeenCalledOnce()
    expect(accepter).not.toHaveBeenCalled()
    expect(screen.getByRole('link', { name: 'En savoir plus' })).toHaveAttribute('href', '/cookies')
  })
})
