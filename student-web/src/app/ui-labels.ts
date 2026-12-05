export function applicationStatusLabel(status: string): string {
  return ({ PENDING: 'Na čekanju', ACCEPTED: 'Prihvaćena', REJECTED: 'Odbijena' } as Record<string, string>)[status] || 'Nepoznat status';
}
