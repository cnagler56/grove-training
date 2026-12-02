'use client';

import dynamic from 'next/dynamic';
import { useEffect, useState } from 'react';
import PublicNav from '@/src/components/PublicNav';
import HomeView from '@/src/components/HomeView';
import { api } from '@/src/lib/api';
import type { HomeContent } from '@/src/lib/homeContent';

// Only owners ever download the editor.
const HomeEditor = dynamic(() => import('@/src/components/HomeEditor'), {
  ssr: false,
  loading: () => <p className="mx-auto max-w-3xl px-4 py-16 opacity-70">Opening the editor...</p>,
});

/**
 * The public home page. Owners also get a bar with "Edit this page", which
 * swaps the page for its editor; everyone else just sees the page.
 */
export default function PublicHome({ initial }: { initial: HomeContent }) {
  const [content, setContent] = useState(initial);
  const [owner, setOwner] = useState(false);
  const [editing, setEditing] = useState(false);
  const [saved, setSaved] = useState(false);

  useEffect(() => {
    api.getMe().then((u) => {
      if (u.roles !== 'OWNER') return;
      setOwner(true);
      // "Edit public home page" in the staff Settings menu opens straight into the editor.
      if (new URLSearchParams(window.location.search).get('edit') === '1') {
        window.history.replaceState(null, '', '/');
        setEditing(true);
      }
      // The page can be a few minutes behind; owners always see what's saved.
      api.homeContent().then(setContent).catch(() => {});
    }).catch(() => {});
  }, []);

  function done(result: HomeContent | null) {
    if (result) setContent(result);
    setSaved(!!result);
    setEditing(false);
    window.scrollTo(0, 0);
  }

  return (
    <>
      <PublicNav bookingUrl={content.bookingUrl} />
      {editing ? (
        <HomeEditor onDone={done} />
      ) : (
        <>
          {owner && (
            <div className="border-b border-[var(--border)] bg-[var(--surface-2)]">
              <div className="mx-auto flex max-w-5xl flex-wrap items-center justify-between gap-3 px-4 py-2 text-sm">
                <span className="font-semibold">
                  {saved ? 'Saved. Customers see your changes now.' : 'You can change prices, hours and wording on this page. Only owners see this bar.'}
                </span>
                <button className="btn" onClick={() => { setSaved(false); setEditing(true); }}>Edit this page</button>
              </div>
            </div>
          )}
          <HomeView content={content} />
        </>
      )}
    </>
  );
}
