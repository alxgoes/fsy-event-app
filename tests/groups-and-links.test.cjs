// Rapazes/moças nas companhias, avisos por grupo e vínculo inscrição ↔ conta (migração 202612030001).
const assert = require('node:assert/strict');
const { before, test } = require('node:test');
const { createDatabase, as, attempt, createUser } = require('./helpers/pg-harness.cjs');
const { loadRoute } = require('./helpers/route-harness.cjs');

const groups = loadRoute('src/types/groups.ts');
const matching = loadRoute('src/lib/registrations/link-matching.ts');

const ID = {
  moca: '20000000-0000-4000-8000-000000000001',
  rapaz: '20000000-0000-4000-8000-000000000002',
  semSexo: '20000000-0000-4000-8000-000000000003',
  consultora: '20000000-0000-4000-8000-000000000004',
  outraCia: '20000000-0000-4000-8000-000000000005',
};

let db;
before(async () => {
  db = await createDatabase();
  await db.exec(`INSERT INTO public.companies (id, name) VALUES ('cia-1','Companhia 1'), ('cia-2','Companhia 2') ON CONFLICT (id) DO NOTHING`);
  await createUser(db, { id: ID.moca, email: 'moca@fsy.test', role: 'jovem', company: 'cia-1', name: 'Ana Moça' });
  await createUser(db, { id: ID.rapaz, email: 'rapaz@fsy.test', role: 'jovem', company: 'cia-1', name: 'Bruno Rapaz' });
  await createUser(db, { id: ID.semSexo, email: 'sem@fsy.test', role: 'jovem', company: 'cia-1', name: 'Sem Sexo' });
  await createUser(db, { id: ID.consultora, email: 'cons@fsy.test', role: 'consultor', company: 'cia-1', name: 'Consultora' });
  await createUser(db, { id: ID.outraCia, email: 'outra@fsy.test', role: 'jovem', company: 'cia-2', name: 'Outra Cia' });
  await db.exec(`UPDATE public.profiles SET gender = 'feminino' WHERE id = '${ID.moca}'`);
  await db.exec(`UPDATE public.profiles SET gender = 'masculino' WHERE id = '${ID.rapaz}'`);
  await db.exec(`UPDATE public.profiles SET counselor_group = 'mocas' WHERE id = '${ID.consultora}'`);
  await db.exec(`INSERT INTO public.announcements (title, content, target_company_id, target_group) VALUES
    ('Geral', 'para todos do evento', NULL, 'todos'),
    ('Cia toda', 'companhia inteira', 'cia-1', 'todos'),
    ('So mocas', 'só as moças', 'cia-1', 'mocas'),
    ('So rapazes', 'só os rapazes', 'cia-1', 'rapazes'),
    ('Outra cia', 'outra companhia', 'cia-2', 'todos')`);
});

async function titlesFor(sub) {
  const res = await as(db, { role: 'authenticated', sub }, (tx) => tx.query('SELECT title FROM public.announcements ORDER BY title'));
  return res.rows.map((r) => r.title);
}

test('jovem só lê avisos da companhia para todos ou para o próprio grupo', async () => {
  assert.deepEqual(await titlesFor(ID.moca), ['Cia toda', 'Geral', 'So mocas']);
  assert.deepEqual(await titlesFor(ID.rapaz), ['Cia toda', 'Geral', 'So rapazes']);
  // Sem sexo definido: nenhum aviso de grupo (a gestão precisa definir no vínculo ou na conta).
  assert.deepEqual(await titlesFor(ID.semSexo), ['Cia toda', 'Geral']);
  assert.deepEqual(await titlesFor(ID.outraCia), ['Geral', 'Outra cia']);
});

test('consultor lê todos os avisos da própria companhia, de ambos os grupos', async () => {
  assert.deepEqual(await titlesFor(ID.consultora), ['Cia toda', 'Geral', 'So mocas', 'So rapazes']);
});

test('ninguém troca o próprio sexo ou grupo pelo navegador; o servidor troca', async () => {
  const selfGender = await attempt(db, { role: 'authenticated', sub: ID.semSexo }, `UPDATE public.profiles SET gender = 'feminino' WHERE id = $1`, [ID.semSexo]);
  assert.equal(selfGender.ok, false);
  const selfGroup = await attempt(db, { role: 'authenticated', sub: ID.consultora }, `UPDATE public.profiles SET counselor_group = 'rapazes' WHERE id = $1`, [ID.consultora]);
  assert.equal(selfGroup.ok, false);
  const server = await attempt(db, { role: 'service_role' }, `UPDATE public.profiles SET gender = 'feminino' WHERE id = $1`, [ID.semSexo]);
  assert.equal(server.ok, true);
  const invalid = await attempt(db, { role: 'service_role' }, `UPDATE public.profiles SET counselor_group = 'todos' WHERE id = $1`, [ID.consultora]);
  assert.equal(invalid.ok, false);
});

test('vínculos inscrição ↔ conta: só o servidor lê, e cada lado tem no máximo um vínculo confirmado', async () => {
  const read = await attempt(db, { role: 'authenticated', sub: ID.consultora }, 'SELECT * FROM public.registration_profile_links');
  assert.equal(read.ok, false);
  await db.exec(`INSERT INTO public.registration_profile_links (registration_dedup_key, profile_id, status) VALUES ('cpf:1', '${ID.moca}', 'confirmado')`);
  const sameRegistration = await attempt(db, { role: 'service_role' }, `INSERT INTO public.registration_profile_links (registration_dedup_key, profile_id, status) VALUES ('cpf:1', $1, 'confirmado')`, [ID.rapaz]);
  assert.equal(sameRegistration.ok, false);
  const sameProfile = await attempt(db, { role: 'service_role' }, `INSERT INTO public.registration_profile_links (registration_dedup_key, profile_id, status) VALUES ('cpf:2', $1, 'confirmado')`, [ID.moca]);
  assert.equal(sameProfile.ok, false);
  // Recusas não ocupam vaga: a mesma conta pode ter várias sugestões recusadas.
  const rejected = await attempt(db, { role: 'service_role' }, `INSERT INTO public.registration_profile_links (registration_dedup_key, profile_id, status) VALUES ('cpf:3', $1, 'recusado')`, [ID.moca]);
  assert.equal(rejected.ok, true);
});

test('grupos: sexo da planilha, grupo do jovem e visibilidade do aviso', () => {
  assert.equal(groups.genderFromRegistrationSex('Sexo feminino'), 'feminino');
  assert.equal(groups.genderFromRegistrationSex('Sexo masculino'), 'masculino');
  assert.equal(groups.genderFromRegistrationSex(''), null);
  assert.equal(groups.groupForGender('feminino'), 'mocas');
  assert.equal(groups.audienceVisibleToYouth('todos', null), true);
  assert.equal(groups.audienceVisibleToYouth('mocas', 'feminino'), true);
  assert.equal(groups.audienceVisibleToYouth('mocas', 'masculino'), false);
  assert.equal(groups.audienceVisibleToYouth('rapazes', null), false);
});

test('sugestão de vínculo: nomes parecidos sobem, nomes diferentes não, e e-mail igual reforça', () => {
  const { scoreMatch, SUGGESTION_THRESHOLD } = matching;
  const same = scoreMatch({ registrationName: 'Ana Beatriz de Souza Lima', accountName: 'Ana Beatriz Souza Lima' });
  assert.ok(same.score >= 75, `esperado nota alta, veio ${same.score}`);
  const typo = scoreMatch({ registrationName: 'Gabriel Henrique Alves', accountName: 'Gabriel Henrrique Alves' });
  assert.ok(typo.score >= SUGGESTION_THRESHOLD);
  const short = scoreMatch({ registrationName: 'Mariana Costa Ribeiro', accountName: 'Mariana Ribeiro' });
  assert.ok(short.score >= SUGGESTION_THRESHOLD, `nome curto da conta deve sugerir, veio ${short.score}`);
  const other = scoreMatch({ registrationName: 'Lucas Almeida', accountName: 'Beatriz Souza' });
  assert.ok(other.score < SUGGESTION_THRESHOLD);
  const email = scoreMatch({ registrationName: 'Lucas Almeida', accountName: 'Lu Almeida', registrationEmail: 'LUCAS@x.test', accountEmail: 'lucas@x.test' });
  assert.ok(email.score >= SUGGESTION_THRESHOLD);
  assert.equal(email.reasons[0], 'Mesmo e-mail');
});
