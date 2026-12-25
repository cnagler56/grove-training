/**
 * Opens the messages app on this phone with the text already written; they press send themselves.
 * Without a phone number it still opens, and they pick the person there.
 */
export default function TextButton({ phone, message, children }: { phone: string | null | undefined; message: string; children: React.ReactNode }) {
  const digits = (phone ?? '').replace(/\D/g, '');
  const to = digits.length === 10 ? `+1${digits}` : digits.length === 11 && digits.startsWith('1') ? `+${digits}` : digits;
  // "?&body=" is the one form both iPhones and Android phones fill in.
  return <a className="btn-ghost inline-flex items-center" href={`sms:${to}?&body=${encodeURIComponent(message)}`}>{children}</a>;
}
