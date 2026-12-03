-- ==============================================================================
-- 2026-12-03 — Rapazes/moças nas companhias e vínculo inscrição ↔ conta
-- * profiles.gender: sexo do jovem (vem do vínculo com a inscrição ou da gestão).
-- * profiles.counselor_group: lado da companhia que o consultor cuida (rapazes|mocas).
-- * announcements.target_group: aviso para a companhia toda, só rapazes ou só moças.
-- * registration_profile_links: decisão da gestão sobre "esta inscrição é esta conta".
-- Idempotente e aditivo. Escrita só pelo servidor (service_role).
-- ==============================================================================
BEGIN;

ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS gender text;
ALTER TABLE public.profiles ADD COLUMN IF NOT EXISTS counselor_group text;
DO $$ BEGIN
  ALTER TABLE public.profiles ADD CONSTRAINT profiles_gender_check CHECK (gender IN ('masculino', 'feminino'));
EXCEPTION WHEN duplicate_object THEN NULL; END $$;
DO $$ BEGIN
  ALTER TABLE public.profiles ADD CONSTRAINT profiles_counselor_group_check CHECK (counselor_group IN ('rapazes', 'mocas'));
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

ALTER TABLE public.announcements ADD COLUMN IF NOT EXISTS target_group text NOT NULL DEFAULT 'todos';
DO $$ BEGIN
  ALTER TABLE public.announcements ADD CONSTRAINT announcements_target_group_check CHECK (target_group IN ('todos', 'rapazes', 'mocas'));
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- Sexo e lado da companhia só pelo servidor (mesma regra de cargo, companhia e foto).
CREATE OR REPLACE FUNCTION public.protect_profile_role()
RETURNS trigger LANGUAGE plpgsql SET search_path = public, pg_temp AS $$
BEGIN
  IF coalesce(auth.role(), '') IN ('anon', 'authenticated') AND (
    NEW.id IS DISTINCT FROM OLD.id OR
    NEW.role IS DISTINCT FROM OLD.role OR
    NEW.company_id IS DISTINCT FROM OLD.company_id OR
    NEW.room IS DISTINCT FROM OLD.room OR
    NEW.suspended_at IS DISTINCT FROM OLD.suspended_at OR
    NEW.avatar_url IS DISTINCT FROM OLD.avatar_url OR
    NEW.avatar_status IS DISTINCT FROM OLD.avatar_status OR
    NEW.avatar_pending_path IS DISTINCT FROM OLD.avatar_pending_path OR
    NEW.avatar_submitted_at IS DISTINCT FROM OLD.avatar_submitted_at OR
    NEW.avatar_reviewed_at IS DISTINCT FROM OLD.avatar_reviewed_at OR
    NEW.avatar_reviewed_by IS DISTINCT FROM OLD.avatar_reviewed_by OR
    NEW.avatar_review_note IS DISTINCT FROM OLD.avatar_review_note OR
    NEW.gender IS DISTINCT FROM OLD.gender OR
    NEW.counselor_group IS DISTINCT FROM OLD.counselor_group
  ) THEN
    RAISE EXCEPTION 'Alterações de cargo, companhia, quarto, acesso, foto ou grupo exigem o servidor.' USING ERRCODE = '42501';
  END IF;
  RETURN NEW;
END;
$$;

-- Leitura direta de avisos (mesmo escopo de GET /api/announcements): o jovem vê os gerais,
-- os da companhia para todos e os do seu grupo; consultor vê todos da própria companhia.
DROP POLICY IF EXISTS announcements_scoped_read ON public.announcements;
CREATE POLICY announcements_scoped_read ON public.announcements FOR SELECT TO authenticated
  USING (
    target_company_id IS NULL
    OR public.get_auth_role()::text IN ('coordenador', 'casal_diretor', 'logistica')
    OR (
      target_company_id = public.get_auth_company()
      AND (
        target_group = 'todos'
        OR public.get_auth_role()::text <> 'jovem'
        OR target_group = (
          SELECT CASE p.gender WHEN 'masculino' THEN 'rapazes' WHEN 'feminino' THEN 'mocas' END
          FROM public.profiles p WHERE p.id = auth.uid()
        )
      )
    )
  );

CREATE TABLE IF NOT EXISTS public.registration_profile_links (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  -- dedup_key é estável entre reimportações da planilha (o id da linha muda).
  registration_dedup_key text NOT NULL,
  profile_id uuid NOT NULL REFERENCES public.profiles(id) ON DELETE CASCADE,
  status text NOT NULL CHECK (status IN ('confirmado', 'recusado')),
  decided_by uuid REFERENCES public.profiles(id) ON DELETE SET NULL,
  decided_at timestamptz NOT NULL DEFAULT now(),
  UNIQUE (registration_dedup_key, profile_id)
);
-- Uma inscrição só pode estar confirmada para uma conta, e uma conta para uma inscrição.
CREATE UNIQUE INDEX IF NOT EXISTS idx_registration_links_confirmed_registration
  ON public.registration_profile_links(registration_dedup_key) WHERE status = 'confirmado';
CREATE UNIQUE INDEX IF NOT EXISTS idx_registration_links_confirmed_profile
  ON public.registration_profile_links(profile_id) WHERE status = 'confirmado';

ALTER TABLE public.registration_profile_links ENABLE ROW LEVEL SECURITY;
ALTER TABLE public.registration_profile_links FORCE ROW LEVEL SECURITY;
REVOKE ALL ON public.registration_profile_links FROM PUBLIC, anon, authenticated;
GRANT ALL ON public.registration_profile_links TO service_role;

NOTIFY pgrst, 'reload schema';
COMMIT;
