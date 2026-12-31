import type { TimeOffRequest } from '@/src/lib/api';

/** Who has approved a request and whose approval it still needs: "Approved by Gia Ray (general manager). Needs the owner." */
export default function TimeOffApprovals({ r }: { r: TimeOffRequest }) {
  if (r.status === 'SENT_BACK') return r.decidedByName ? <div className="mt-0.5 text-xs opacity-70">Sent back by {r.decidedByName}</div> : null;
  const given = r.approvals.filter((a) => a.name);
  const needed = r.approvals.filter((a) => !a.name);
  // Requests approved before both approvals were needed only know who answered.
  const by = given.length > 0 ? given.map((a) => `${a.name} (${a.roleLabel.toLowerCase()})`).join(' and ')
    : r.status === 'APPROVED' ? r.decidedByName : null;
  if (!by && needed.length === 0) return null;
  return (
    <div className="mt-0.5 text-xs">
      {by && <span className="font-semibold text-[var(--success)]">Approved by {by}. </span>}
      {needed.length > 0 && (
        <span className="font-semibold text-[var(--warn)]">Needs the {needed.map((a) => a.roleLabel.toLowerCase()).join(' and the ')}.</span>
      )}
    </div>
  );
}
