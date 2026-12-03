import { createAdminClient } from "@/lib/supabase/admin";
import { requireIdentity, json, serverError } from "@/lib/auth/guard";
import { isSameOriginRequest } from "@/lib/security/origin";
import { loadAllAccounts } from "@/lib/accounts/service";
import { scoreMatch, SUGGESTION_THRESHOLD } from "@/lib/registrations/link-matching";
import { genderFromRegistrationSex } from "@/types/groups";
import {
  registrationLinkDecisionSchema,
  type RegistrationLinkAccount,
  type RegistrationLinkPerson,
  type RegistrationLinksResponse,
  type RegistrationLinkSuggestion,
} from "@/types/registration-links";
import type { AccountSummary } from "@/types/accounts";

export const dynamic = "force-dynamic";

interface RegistrationRow {
  dedup_key: string;
  role_category: "Participante" | "Consultor";
  status: string;
  full_name_normalized: string;
  birth_date_iso: string | null;
  sex: string | null;
  stake_name: string | null;
  ward_name: string | null;
  email: string | null;
  phone_raw: string | null;
}

interface LinkRow {
  registration_dedup_key: string;
  profile_id: string;
  status: "confirmado" | "recusado";
  decided_by: string | null;
  decided_at: string;
}

const MAX_SUGGESTIONS_PER_REGISTRATION = 3;

function isCancelled(status: string) {
  return /cancel/i.test(status);
}

function toPerson(row: RegistrationRow): RegistrationLinkPerson {
  return {
    dedup_key: row.dedup_key,
    full_name: row.full_name_normalized,
    role_category: row.role_category,
    status: row.status,
    birth_date: row.birth_date_iso,
    sex: row.sex,
    stake_name: row.stake_name,
    ward_name: row.ward_name,
    email: row.email,
    phone: row.phone_raw,
  };
}

function toAccount(a: AccountSummary): RegistrationLinkAccount {
  return {
    profile_id: a.id,
    full_name: a.full_name,
    email: a.email,
    role: a.role ?? "jovem",
    company_id: a.company_id,
    company_name: a.company_name,
    stake: a.stake,
    gender: a.gender,
  };
}

/** Participante da planilha ↔ conta de jovem; consultor da planilha ↔ conta de consultor. */
function compatibleRole(category: RegistrationRow["role_category"], role: string | null) {
  return category === "Consultor" ? role === "consultor" : role === "jovem" || role === null;
}

async function loadAll(db: ReturnType<typeof createAdminClient>) {
  const [regs, links, accounts] = await Promise.all([
    db
      .from("event_registrations")
      .select("dedup_key, role_category, status, full_name_normalized, birth_date_iso, sex, stake_name, ward_name, email, phone_raw")
      .limit(5000),
    db.from("registration_profile_links").select("registration_dedup_key, profile_id, status, decided_by, decided_at"),
    loadAllAccounts(db),
  ]);
  if (regs.error) throw regs.error;
  if (links.error) throw links.error;
  return { registrations: (regs.data ?? []) as RegistrationRow[], links: (links.data ?? []) as LinkRow[], accounts };
}

export async function GET() {
  const auth = await requireIdentity("userManagers");
  if (auth.response) return auth.response;
  try {
    const db = createAdminClient();
    const { registrations, links, accounts } = await loadAll(db);
    const accountById = new Map(accounts.map((a) => [a.id, a]));
    const regByKey = new Map(registrations.map((r) => [r.dedup_key, r]));

    const confirmed = links.filter((l) => l.status === "confirmado");
    const linkedRegs = new Set(confirmed.map((l) => l.registration_dedup_key));
    const linkedProfiles = new Set(confirmed.map((l) => l.profile_id));
    const rejected = new Set(links.filter((l) => l.status === "recusado").map((l) => `${l.registration_dedup_key}|${l.profile_id}`));

    const candidates = accounts.filter((a) => a.status !== "sem_perfil" && !a.suspended && !linkedProfiles.has(a.id));
    const suggestions: RegistrationLinkSuggestion[] = [];
    let unmatched = 0;

    for (const reg of registrations) {
      if (isCancelled(reg.status) || linkedRegs.has(reg.dedup_key)) continue;
      const scored = candidates
        .filter((a) => compatibleRole(reg.role_category, a.role) && !rejected.has(`${reg.dedup_key}|${a.id}`))
        .map((a) => ({
          a,
          ...scoreMatch({
            registrationName: reg.full_name_normalized,
            registrationEmail: reg.email,
            registrationPhone: reg.phone_raw,
            accountName: a.full_name,
            accountEmail: a.email,
            accountPhone: a.phone,
          }),
        }))
        .filter((m) => m.score >= SUGGESTION_THRESHOLD)
        .sort((x, y) => y.score - x.score)
        .slice(0, MAX_SUGGESTIONS_PER_REGISTRATION);
      if (!scored.length) unmatched += 1;
      for (const m of scored) {
        suggestions.push({ registration: toPerson(reg), account: toAccount(m.a), score: m.score, reasons: m.reasons });
      }
    }
    suggestions.sort((x, y) => y.score - x.score);

    const body: RegistrationLinksResponse = {
      suggestions,
      confirmed: confirmed
        .map((l) => {
          const reg = regByKey.get(l.registration_dedup_key);
          const acc = accountById.get(l.profile_id);
          if (!reg || !acc) return null;
          return {
            registration: toPerson(reg),
            account: toAccount(acc),
            decided_at: l.decided_at,
            decided_by_name: l.decided_by ? accountById.get(l.decided_by)?.full_name ?? null : null,
          };
        })
        .filter((v): v is NonNullable<typeof v> => v !== null)
        .sort((x, y) => x.registration.full_name.localeCompare(y.registration.full_name, "pt-BR")),
      unmatched_registrations: unmatched,
    };
    return json(body);
  } catch (err) {
    return serverError("registration-links.list", err);
  }
}

export async function POST(request: Request) {
  if (!isSameOriginRequest(request)) return json({ error: "Origem não permitida." }, 403);
  const auth = await requireIdentity("userManagers");
  if (auth.response) return auth.response;
  const parsed = registrationLinkDecisionSchema.safeParse(await request.json().catch(() => null));
  if (!parsed.success) return json({ error: parsed.error.issues[0]?.message ?? "Dados inválidos." }, 400);
  const { registration_dedup_key: key, profile_id: profileId, decision } = parsed.data;

  try {
    const db = createAdminClient();
    const [{ data: reg, error: regError }, { data: profile, error: profileError }] = await Promise.all([
      db.from("event_registrations").select("dedup_key, sex, stake_name, phone_raw, status").eq("dedup_key", key).maybeSingle(),
      db.from("profiles").select("id, gender, stake, phone").eq("id", profileId).maybeSingle(),
    ]);
    if (regError) return serverError("registration-links.reg", regError);
    if (profileError) return serverError("registration-links.profile", profileError);
    if (!reg || !profile) return json({ error: "Inscrição ou conta não encontrada." }, 404);

    if (decision === "recusar") {
      const { error } = await db
        .from("registration_profile_links")
        .upsert(
          { registration_dedup_key: key, profile_id: profileId, status: "recusado", decided_by: auth.identity.user.id, decided_at: new Date().toISOString() },
          { onConflict: "registration_dedup_key,profile_id" }
        );
      if (error) return serverError("registration-links.reject", error);
      return json({ success: true });
    }

    const [byReg, byProfile] = await Promise.all([
      db.from("registration_profile_links").select("registration_dedup_key, profile_id").eq("status", "confirmado").eq("registration_dedup_key", key),
      db.from("registration_profile_links").select("registration_dedup_key, profile_id").eq("status", "confirmado").eq("profile_id", profileId),
    ]);
    if (byReg.error) return serverError("registration-links.taken", byReg.error);
    if (byProfile.error) return serverError("registration-links.taken", byProfile.error);
    const taken = [...(byReg.data ?? []), ...(byProfile.data ?? [])];
    if (taken.some((t) => t.registration_dedup_key !== key || t.profile_id !== profileId)) {
      return json({ error: "Esta inscrição ou esta conta já está vinculada a outra pessoa. Desfaça o vínculo anterior antes." }, 409);
    }

    const { error } = await db
      .from("registration_profile_links")
      .upsert(
        { registration_dedup_key: key, profile_id: profileId, status: "confirmado", decided_by: auth.identity.user.id, decided_at: new Date().toISOString() },
        { onConflict: "registration_dedup_key,profile_id" }
      );
    if (error) {
      if (error.code === "23505") return json({ error: "Esta inscrição ou esta conta já está vinculada a outra pessoa." }, 409);
      return serverError("registration-links.confirm", error);
    }

    // Une as informações num só perfil: completa o que a conta ainda não tem, sem sobrescrever.
    const updates: Record<string, unknown> = {};
    const gender = genderFromRegistrationSex(reg.sex);
    if (gender && !profile.gender) updates.gender = gender;
    if (reg.stake_name && !profile.stake) updates.stake = reg.stake_name;
    if (reg.phone_raw && !profile.phone) updates.phone = reg.phone_raw;
    if (Object.keys(updates).length) {
      updates.updated_at = new Date().toISOString();
      const { error: updateError } = await db.from("profiles").update(updates).eq("id", profileId);
      if (updateError) return serverError("registration-links.merge", updateError);
    }
    return json({ success: true, filled: Object.keys(updates).filter((k) => k !== "updated_at") });
  } catch (err) {
    return serverError("registration-links.decide", err);
  }
}

export async function DELETE(request: Request) {
  if (!isSameOriginRequest(request)) return json({ error: "Origem não permitida." }, 403);
  const auth = await requireIdentity("userManagers");
  if (auth.response) return auth.response;
  const profileId = new URL(request.url).searchParams.get("profile_id") ?? "";
  if (!/^[0-9a-f-]{36}$/i.test(profileId)) return json({ error: "Conta inválida." }, 400);
  try {
    const { error } = await createAdminClient()
      .from("registration_profile_links")
      .delete()
      .eq("profile_id", profileId)
      .eq("status", "confirmado");
    if (error) return serverError("registration-links.unlink", error);
    return json({ success: true });
  } catch (err) {
    return serverError("registration-links.unlink", err);
  }
}
