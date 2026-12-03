"use client";

import { startTransition, useCallback, useEffect, useState } from "react";
import { Check, Link2, Loader2, Unlink, X } from "lucide-react";
import { cn } from "@/lib/utils";
import { btn, Notice, Panel } from "@/components/admin/RegistrationsUi";
import type {
  RegistrationLinkConfirmed,
  RegistrationLinkPerson,
  RegistrationLinkAccount,
  RegistrationLinksResponse,
  RegistrationLinkSuggestion,
} from "@/types/registration-links";

const ROLE_LABEL: Record<string, string> = { jovem: "Jovem", consultor: "Consultor(a)" };

async function readJson<T>(res: Response): Promise<T> {
  const body = await res.json().catch(() => ({}));
  if (!res.ok || (body as { error?: string }).error) throw new Error((body as { error?: string }).error || "Não foi possível concluir. Tente de novo.");
  return body as T;
}

function formatBirth(iso: string | null) {
  if (!iso || !/^\d{4}-\d{2}-\d{2}$/.test(iso)) return null;
  const [y, m, d] = iso.split("-");
  return `${d}/${m}/${y}`;
}

function PersonCard({ title, lines }: { title: string; lines: Array<string | null | undefined> }) {
  return (
    <div className="min-w-0 flex-1 rounded-2xl bg-slate-50 p-3 dark:bg-slate-950">
      <p className="text-xs font-semibold text-slate-600 dark:text-slate-400">{title}</p>
      {lines.filter(Boolean).map((line, i) => (
        <p key={i} className={cn("break-words [overflow-wrap:anywhere]", i === 0 ? "text-[15px] font-semibold text-slate-950 dark:text-white" : "text-sm text-slate-700 dark:text-slate-300")}>
          {line}
        </p>
      ))}
    </div>
  );
}

const registrationLines = (r: RegistrationLinkPerson) => [
  r.full_name,
  [r.role_category, r.status].filter(Boolean).join(" · "),
  [formatBirth(r.birth_date) ? `Nascimento ${formatBirth(r.birth_date)}` : null, r.sex?.replace(/^Sexo\s+/i, "")].filter(Boolean).join(" · ") || null,
  [r.stake_name, r.ward_name].filter(Boolean).join(" · ") || null,
  r.email,
];

const accountLines = (a: RegistrationLinkAccount) => [
  a.full_name,
  [ROLE_LABEL[a.role] ?? a.role, a.company_name].filter(Boolean).join(" · "),
  a.email,
  a.stake,
];

/**
 * Vínculos entre inscrições da planilha e contas do portal. O sistema sugere pares com nome
 * parecido (ou mesmo e-mail/telefone); a gestão confirma ou recusa cada um. Nada é unido sozinho.
 */
export function RegistrationLinks() {
  const [data, setData] = useState<RegistrationLinksResponse | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [busy, setBusy] = useState<string | null>(null);

  const load = useCallback(async () => {
    setError(null);
    try {
      setData(await readJson<RegistrationLinksResponse>(await fetch("/api/admin/registration-links", { cache: "no-store" })));
    } catch (err) {
      setError(err instanceof Error ? err.message : "Não foi possível carregar os vínculos.");
    }
  }, []);

  useEffect(() => {
    startTransition(() => {
      void load();
    });
  }, [load]);

  async function decide(s: RegistrationLinkSuggestion, decision: "confirmar" | "recusar") {
    const key = `${s.registration.dedup_key}|${s.account.profile_id}`;
    setBusy(key);
    setNotice(null);
    setError(null);
    try {
      const body = await readJson<{ filled?: string[] }>(
        await fetch("/api/admin/registration-links", {
          method: "POST",
          headers: { "Content-Type": "application/json" },
          body: JSON.stringify({ registration_dedup_key: s.registration.dedup_key, profile_id: s.account.profile_id, decision }),
        })
      );
      if (decision === "confirmar") {
        const filled = (body.filled ?? []).map((f) => ({ gender: "sexo", stake: "estaca", phone: "telefone" })[f] ?? f);
        setNotice(
          `${s.account.full_name} vinculado(a) à inscrição.${filled.length ? ` Completado no perfil: ${filled.join(", ")}.` : ""}`
        );
      } else {
        setNotice("Sugestão recusada. Ela não aparece mais.");
      }
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Não foi possível registrar a decisão.");
    } finally {
      setBusy(null);
    }
  }

  async function unlink(c: RegistrationLinkConfirmed) {
    if (!window.confirm(`Desfazer o vínculo entre a inscrição de ${c.registration.full_name} e a conta de ${c.account.full_name}?`)) return;
    setBusy(c.account.profile_id);
    setError(null);
    try {
      await readJson(await fetch(`/api/admin/registration-links?profile_id=${encodeURIComponent(c.account.profile_id)}`, { method: "DELETE" }));
      setNotice("Vínculo desfeito.");
      await load();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Não foi possível desfazer o vínculo.");
    } finally {
      setBusy(null);
    }
  }

  return (
    <div className="space-y-5">
      <Panel
        title="Contas para vincular"
        description="Comparamos o nome de cada inscrito com as contas criadas no portal. Confira e confirme só quando for a mesma pessoa: aí a inscrição e a conta passam a ser um só perfil (o sexo, a estaca e o telefone da planilha completam a conta)."
      >
        {error && <Notice tone="error" role="alert">{error}</Notice>}
        {notice && <Notice tone="ok" role="status">{notice}</Notice>}
        {!data ? (
          <div className="space-y-3" aria-busy>
            {[0, 1].map((i) => <div key={i} className="h-28 animate-pulse rounded-2xl bg-slate-200/70 dark:bg-slate-800" />)}
          </div>
        ) : data.suggestions.length === 0 ? (
          <p className="text-[15px] text-slate-600 dark:text-slate-300">
            Nenhuma sugestão pendente.{data.unmatched_registrations > 0 ? ` ${data.unmatched_registrations} inscrição(ões) ainda sem conta parecida no portal.` : ""}
          </p>
        ) : (
          <ul className="space-y-3">
            {data.suggestions.map((s) => {
              const key = `${s.registration.dedup_key}|${s.account.profile_id}`;
              return (
                <li key={key} className="rounded-3xl border border-slate-200/80 bg-white p-4 dark:border-slate-800 dark:bg-slate-900">
                  <div className="mb-3 flex flex-wrap items-center gap-2">
                    <span className={cn("rounded-full px-2.5 py-0.5 text-xs font-semibold", s.score >= 80 ? "bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-200" : "bg-[#FFE48A] text-slate-950")}>
                      {s.score >= 80 ? "Muito parecido" : "Parecido"}
                    </span>
                    {s.reasons.map((r) => (
                      <span key={r} className="text-xs text-slate-600 dark:text-slate-400">{r}</span>
                    ))}
                  </div>
                  <div className="flex flex-col gap-2 sm:flex-row">
                    <PersonCard title="Inscrição (planilha)" lines={registrationLines(s.registration)} />
                    <PersonCard title="Conta no portal" lines={accountLines(s.account)} />
                  </div>
                  <div className="mt-3 flex flex-wrap gap-2">
                    <button type="button" className={cn(btn.primary, "min-h-11")} disabled={busy === key} onClick={() => void decide(s, "confirmar")}>
                      {busy === key ? <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" /> : <Check className="h-4 w-4" aria-hidden="true" />}
                      É a mesma pessoa
                    </button>
                    <button type="button" className={cn(btn.secondary, "min-h-11")} disabled={busy === key} onClick={() => void decide(s, "recusar")}>
                      <X className="h-4 w-4" aria-hidden="true" /> Não é a mesma pessoa
                    </button>
                  </div>
                </li>
              );
            })}
          </ul>
        )}
      </Panel>

      <Panel title={`Vinculados${data ? ` (${data.confirmed.length})` : ""}`} description="Inscrições já unidas a uma conta do portal.">
        {data && data.confirmed.length === 0 ? (
          <p className="text-[15px] text-slate-600 dark:text-slate-300">Nenhum vínculo confirmado ainda.</p>
        ) : (
          <ul className="divide-y divide-slate-100 dark:divide-slate-800">
            {(data?.confirmed ?? []).map((c) => (
              <li key={c.account.profile_id} className="flex flex-wrap items-center gap-3 py-3">
                <Link2 className="h-4 w-4 shrink-0 text-[#007DA5]" aria-hidden="true" />
                <div className="min-w-0 flex-1">
                  <p className="break-words text-[15px] font-medium text-slate-950 [overflow-wrap:anywhere] dark:text-white">{c.registration.full_name}</p>
                  <p className="break-words text-sm text-slate-600 [overflow-wrap:anywhere] dark:text-slate-300">
                    Conta: {c.account.full_name}{c.account.email ? ` · ${c.account.email}` : ""}{c.decided_by_name ? ` · confirmado por ${c.decided_by_name}` : ""}
                  </p>
                </div>
                <button type="button" className={cn(btn.ghost, "min-h-11")} disabled={busy === c.account.profile_id} onClick={() => void unlink(c)}>
                  <Unlink className="h-4 w-4" aria-hidden="true" /> Desfazer
                </button>
              </li>
            ))}
          </ul>
        )}
      </Panel>
    </div>
  );
}
