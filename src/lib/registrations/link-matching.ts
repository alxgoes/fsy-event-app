/**
 * Sugestões de vínculo entre inscrições e contas. Puro e determinístico (testável sem banco).
 * Nunca decide sozinho: devolve pares com nota e motivos para a gestão confirmar.
 */

const CONNECTORS = new Set(["de", "da", "do", "das", "dos", "e", "d"]);

export function nameTokens(name: string | null | undefined): string[] {
  return (name ?? "")
    .normalize("NFD")
    .replace(/[̀-ͯ]/g, "")
    .toLowerCase()
    .replace(/[^a-z\s]/g, " ")
    .split(/\s+/)
    .filter((t) => t.length > 0 && !CONNECTORS.has(t));
}

function levenshtein(a: string, b: string): number {
  if (a === b) return 0;
  if (!a.length) return b.length;
  if (!b.length) return a.length;
  let prev = Array.from({ length: b.length + 1 }, (_, i) => i);
  for (let i = 1; i <= a.length; i++) {
    const cur = [i];
    for (let j = 1; j <= b.length; j++) {
      cur[j] = Math.min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
    }
    prev = cur;
  }
  return prev[b.length];
}

/** Semelhança entre 0 e 1 de dois tokens, tolerante a erro de digitação. */
function tokenSimilarity(a: string, b: string): number {
  if (a === b) return 1;
  const max = Math.max(a.length, b.length);
  return max === 0 ? 0 : 1 - levenshtein(a, b) / max;
}

export interface MatchInput {
  registrationName: string;
  registrationEmail?: string | null;
  registrationPhone?: string | null;
  accountName: string;
  accountEmail?: string | null;
  accountPhone?: string | null;
}

export interface MatchResult {
  score: number;
  reasons: string[];
}

const digits = (v: string | null | undefined) => (v ?? "").replace(/\D/g, "").slice(-11);

export function scoreMatch(input: MatchInput): MatchResult {
  const reasons: string[] = [];
  const reg = nameTokens(input.registrationName);
  const acc = nameTokens(input.accountName);
  let score = 0;

  if (reg.length && acc.length) {
    // Cada token da conta (geralmente mais curta) procura o melhor par na inscrição.
    const [shorter, longer] = acc.length <= reg.length ? [acc, reg] : [reg, acc];
    const best = shorter.map((t) => Math.max(...longer.map((u) => tokenSimilarity(t, u))));
    const coverage = best.reduce((s, v) => s + v, 0) / shorter.length;
    const firstMatches = tokenSimilarity(reg[0], acc[0]) >= 0.85;
    score = Math.round(coverage * (firstMatches ? 80 : 55));
    if (coverage >= 0.98 && shorter.length === longer.length) reasons.push("Mesmo nome");
    else if (coverage >= 0.85) reasons.push("Nome muito parecido");
    else if (coverage >= 0.65) reasons.push("Nome parecido");
    if (!firstMatches) reasons.push("Primeiro nome diferente");
  }

  const regEmail = (input.registrationEmail ?? "").trim().toLowerCase();
  const accEmail = (input.accountEmail ?? "").trim().toLowerCase();
  if (regEmail && accEmail && regEmail === accEmail) {
    score += 30;
    reasons.unshift("Mesmo e-mail");
  }
  const regPhone = digits(input.registrationPhone);
  const accPhone = digits(input.accountPhone);
  if (regPhone.length >= 10 && regPhone === accPhone) {
    score += 15;
    reasons.push("Mesmo telefone");
  }
  return { score: Math.min(100, score), reasons };
}

/** Nota mínima para sugerir um par à gestão. */
export const SUGGESTION_THRESHOLD = 55;
