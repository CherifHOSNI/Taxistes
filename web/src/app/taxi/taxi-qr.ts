import qrcode from 'qrcode-generator';

/** Where a taxi's QR code leads: its public page, marked as reached from inside the car. */
export function taxiQrUrl(origin: string, taxi: { plate?: string; number?: string; governorate?: string }): string {
  const params = new URLSearchParams();
  if (taxi.plate) {
    params.set('plate', taxi.plate);
  } else {
    if (taxi.number) params.set('number', taxi.number);
    if (taxi.governorate) params.set('governorate', taxi.governorate);
  }
  params.set('qr', '1');
  return `${origin}/taxi?${params}`;
}

/** The QR code as one SVG path of unit squares, `size` modules wide (quiet zone included). */
export function qrPath(text: string): { d: string; size: number } {
  const qr = qrcode(0, 'M');
  qr.addData(text, 'Byte');
  qr.make();
  const count = qr.getModuleCount();
  const margin = 4;
  let d = '';
  for (let row = 0; row < count; row++) {
    for (let col = 0; col < count; col++) {
      if (qr.isDark(row, col)) d += `M${col + margin} ${row + margin}h1v1h-1z`;
    }
  }
  return { d, size: count + 2 * margin };
}
