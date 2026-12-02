import PublicHome from '@/src/components/PublicHome';
import { loadHomeContent } from '@/src/lib/homeContentServer';

// Built ahead of time so customers never wait on the backend. Rebuilt right
// after the owner saves (app/refresh-home), and at most every 10 minutes otherwise.
export const revalidate = 600;

/** Public home page for customers and visitors. The owner edits its content on the page itself. */
export default async function HomePage() {
  return <PublicHome initial={await loadHomeContent()} />;
}
