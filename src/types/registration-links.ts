import { z } from "zod";

/**
 * Vínculo entre uma inscrição da planilha oficial e uma conta do portal.
 * O sistema só SUGERE pares parecidos; a gestão confirma ou recusa cada um.
 *
 * GET    /api/admin/registration-links        → RegistrationLinksResponse
 * POST   /api/admin/registration-links        { registration_dedup_key, profile_id, decision } → { success: true }
 * DELETE /api/admin/registration-links?profile_id=… → desfaz um vínculo confirmado
 */

export interface RegistrationLinkPerson {
  dedup_key: string;
  full_name: string;
  role_category: "Participante" | "Consultor";
  status: string;
  birth_date: string | null;
  sex: string | null;
  stake_name: string | null;
  ward_name: string | null;
  email: string | null;
  phone: string | null;
}

export interface RegistrationLinkAccount {
  profile_id: string;
  full_name: string;
  email: string | null;
  role: string;
  company_id: string | null;
  company_name: string | null;
  stake: string | null;
  gender: string | null;
}

export interface RegistrationLinkSuggestion {
  registration: RegistrationLinkPerson;
  account: RegistrationLinkAccount;
  /** 0–100: quão parecidos são. Nunca vincula sozinho. */
  score: number;
  /** Motivos em pt-BR ("Mesmo e-mail", "Nome muito parecido"…). */
  reasons: string[];
}

export interface RegistrationLinkConfirmed {
  registration: RegistrationLinkPerson;
  account: RegistrationLinkAccount;
  decided_at: string;
  decided_by_name: string | null;
}

export interface RegistrationLinksResponse {
  suggestions: RegistrationLinkSuggestion[];
  confirmed: RegistrationLinkConfirmed[];
  /** Inscrições ativas ainda sem conta vinculada e sem sugestão. */
  unmatched_registrations: number;
}

export const registrationLinkDecisionSchema = z.object({
  registration_dedup_key: z.string().trim().min(3).max(300),
  profile_id: z.string().uuid("Conta inválida."),
  decision: z.enum(["confirmar", "recusar"], { message: "Decisão inválida." }),
});
export type RegistrationLinkDecision = z.infer<typeof registrationLinkDecisionSchema>;
