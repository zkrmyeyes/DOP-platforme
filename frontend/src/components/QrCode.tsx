import { useMemo } from 'react'
import qrcode from 'qrcode-generator'

interface QrCodeProps {
  /** Texte à encoder (ici l'URI otpauth:// de l'application d'authentification). */
  value: string
  /** Texte alternatif. */
  label: string
  size?: number
}

// QR code généré dans le navigateur (aucun service tiers ne voit le secret), affiché en image SVG.
export function QrCode({ value, label, size = 200 }: QrCodeProps) {
  const src = useMemo(() => {
    const qr = qrcode(0, 'M')
    qr.addData(value)
    qr.make()
    const svg = qr.createSvgTag({ cellSize: 4, margin: 4, scalable: true })
    return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`
  }, [value])
  return <img className="dop-qrcode" src={src} alt={label} width={size} height={size} />
}
