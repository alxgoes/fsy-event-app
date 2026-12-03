import { z } from "zod";

/**
 * Cada companhia tem um consultor que cuida dos rapazes e uma consultora que cuida das moças
 * (às vezes um trio). Avisos podem ir para a companhia toda ou só para um dos grupos.
 */
export const GENDERS = ["masculino", "feminino"] as const;
export type Gender = (typeof GENDERS)[number];

export const COUNSELOR_GROUPS = ["rapazes", "mocas"] as const;
export type CounselorGroup = (typeof COUNSELOR_GROUPS)[number];

export const ANNOUNCEMENT_AUDIENCES = ["todos", "rapazes", "mocas"] as const;
export type AnnouncementAudience = (typeof ANNOUNCEMENT_AUDIENCES)[number];

/** Até três consultores por companhia (normalmente dois: um para rapazes, uma para moças). */
export const MAX_COUNSELORS_PER_COMPANY = 3;

export const GENDER_LABELS: Record<Gender, string> = { masculino: "Masculino", feminino: "Feminino" };
export const COUNSELOR_GROUP_LABELS: Record<CounselorGroup, string> = { rapazes: "Rapazes", mocas: "Moças" };
export const AUDIENCE_LABELS: Record<AnnouncementAudience, string> = {
  todos: "Companhia toda",
  rapazes: "Só os rapazes",
  mocas: "Só as moças",
};

export const genderSchema = z.enum(GENDERS, { message: "Sexo inválido." });
export const counselorGroupSchema = z.enum(COUNSELOR_GROUPS, { message: "Grupo inválido." });
export const announcementAudienceSchema = z.enum(ANNOUNCEMENT_AUDIENCES, { message: "Público inválido." });

/** Grupo da companhia ao qual o jovem pertence. Sem sexo definido, nenhum. */
export function groupForGender(gender: string | null | undefined): CounselorGroup | null {
  if (gender === "masculino") return "rapazes";
  if (gender === "feminino") return "mocas";
  return null;
}

/** "Sexo masculino" / "Sexo feminino" (planilha oficial) → valor do perfil. */
export function genderFromRegistrationSex(sex: string | null | undefined): Gender | null {
  const value = (sex ?? "").normalize("NFD").replace(/[̀-ͯ]/g, "").toLowerCase();
  if (value.includes("feminino")) return "feminino";
  if (value.includes("masculino")) return "masculino";
  return null;
}

/** Aviso visível para este jovem? Avisos para "todos" sempre; para um grupo, só se for o dele. */
export function audienceVisibleToYouth(audience: string | null | undefined, gender: string | null | undefined): boolean {
  if (!audience || audience === "todos") return true;
  return audience === groupForGender(gender);
}
