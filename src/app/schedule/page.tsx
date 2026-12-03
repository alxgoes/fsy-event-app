"use client";

import React, { Suspense, useEffect, useMemo, useRef, useState } from "react";
import { useSearchParams } from "next/navigation";
import { AnimatePresence, motion, useReducedMotion } from "framer-motion";
import { BookOpen, CalendarDays, ChevronDown, ClipboardList, Clock, Lock, MapPin, Music, Shirt, Sparkles, Users, Utensils, type LucideIcon } from "lucide-react";
import { Header } from "@/components/layout/Header";
import { OFFICIAL_FSY_SCHEDULE } from "@/data/officialSchedule";
import { useProfile } from "@/lib/supabase/useProfile";
import { effectiveEndTime, eventClock, getSchedule, isStaffOnlyActivity, scheduleVisibleTo, type ScheduleItem } from "@/services/scheduleService";
import { cn } from "@/lib/utils";

const DAY_DATES: Record<string, string> = {
  dia0: "2027-02-05",
  dia1: "2027-02-06",
  dia2: "2027-02-07",
  dia3: "2027-02-08",
  dia4: "2027-02-09",
  dia5: "2027-02-10",
};
const WEEKDAY: Record<string, string> = { dia0: "Sex", dia1: "Sáb", dia2: "Dom", dia3: "Seg", dia4: "Ter", dia5: "Qua" };
const WEEKDAY_FULL: Record<string, string> = { dia0: "Sexta", dia1: "Sábado", dia2: "Domingo", dia3: "Segunda", dia4: "Terça", dia5: "Quarta" };

/**
 * Atividades para todos: uma cor e um ícone por tipo (as mesmas do app Android). Atividades só da equipe:
 * cartão neutro e tracejado, com o selo "Só equipe" (cor nunca é o único sinal).
 */
type CategoryLook = { icon: LucideIcon; bar: string; chip: string; tag: string };
const CATEGORY_LOOK: Record<string, CategoryLook> = {
  Espiritual: {
    icon: BookOpen,
    bar: "bg-[#007DA5]",
    chip: "bg-[#007DA5]/15 text-[#005E7C] dark:bg-[#007DA5]/25 dark:text-[#7DE3F4]",
    tag: "bg-[#007DA5]/10 text-[#005E7C] dark:bg-[#007DA5]/20 dark:text-[#7DE3F4]",
  },
  Alimentação: {
    icon: Utensils,
    bar: "bg-[#93C742]",
    chip: "bg-[#93C742]/20 text-[#3F6212] dark:bg-[#93C742]/20 dark:text-[#BEF264]",
    tag: "bg-[#93C742]/15 text-[#3F6212] dark:bg-[#93C742]/15 dark:text-[#D9F99D]",
  },
  Show: {
    icon: Music,
    bar: "bg-[#FC4E6D]",
    chip: "bg-[#FC4E6D]/15 text-[#BE123C] dark:bg-[#FC4E6D]/20 dark:text-[#FDA4AF]",
    tag: "bg-[#FC4E6D]/10 text-[#BE123C] dark:bg-[#FC4E6D]/15 dark:text-[#FECDD3]",
  },
  Baile: {
    icon: Music,
    bar: "bg-[#FC4E6D]",
    chip: "bg-[#FC4E6D]/15 text-[#BE123C] dark:bg-[#FC4E6D]/20 dark:text-[#FDA4AF]",
    tag: "bg-[#FC4E6D]/10 text-[#BE123C] dark:bg-[#FC4E6D]/15 dark:text-[#FECDD3]",
  },
  Atividade: {
    icon: Users,
    bar: "bg-[#F68D2E]",
    chip: "bg-[#F68D2E]/15 text-[#9A3412] dark:bg-[#F68D2E]/20 dark:text-[#FDBA74]",
    tag: "bg-[#F68D2E]/15 text-[#9A3412] dark:bg-[#F68D2E]/15 dark:text-[#FED7AA]",
  },
  Logística: {
    icon: ClipboardList,
    bar: "bg-[#01B6D1]",
    chip: "bg-[#01B6D1]/15 text-[#0E7490] dark:bg-[#01B6D1]/20 dark:text-[#67E8F9]",
    tag: "bg-[#01B6D1]/10 text-[#0E7490] dark:bg-[#01B6D1]/15 dark:text-[#A5F3FC]",
  },
};
const DEFAULT_LOOK: CategoryLook = {
  icon: Sparkles,
  bar: "bg-[#FFB81C]",
  chip: "bg-[#FFE48A]/50 text-[#854D0E] dark:bg-[#FFE48A]/15 dark:text-[#FFE48A]",
  tag: "bg-[#FFE48A]/40 text-[#854D0E] dark:bg-[#FFE48A]/10 dark:text-[#FFE48A]",
};
const STAFF_LOOK: CategoryLook = {
  icon: Lock,
  bar: "bg-slate-300 dark:bg-slate-600",
  chip: "bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300",
  tag: "bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-200",
};

const toMinutes = (hhmm: string) => {
  const [h, m] = hhmm.split(":").map(Number);
  return h * 60 + m;
};
function durationLabel(start: string, end: string | null) {
  if (!end) return null;
  const mins = toMinutes(end) - toMinutes(start);
  if (!(mins > 0)) return null;
  const h = Math.floor(mins / 60);
  const m = mins % 60;
  return h ? (m ? `${h}h${String(m).padStart(2, "0")}` : `${h}h`) : `${m} min`;
}

function Activity({ item, live, past, progress }: { item: ScheduleItem; live: boolean; past: boolean; progress: number }) {
  const [open, setOpen] = useState(false);
  const end = item.end_time && /^\d{2}:\d{2}$/.test(item.end_time) ? item.end_time : null;
  const staff = isStaffOnlyActivity(item);
  const look = staff ? STAFF_LOOK : CATEGORY_LOOK[item.category] ?? DEFAULT_LOOK;
  const Icon = look.icon;
  const duration = durationLabel(item.start_time, end);
  return (
    <li id={`atividade-${item.id}`} className="relative scroll-mt-28 pl-[4.25rem]">
      <div className="absolute left-0 top-3.5 w-12 text-right">
        <p className={cn("fsy-figure text-[15px] font-bold leading-tight", live ? "text-[#007DA5] dark:text-[#7DE3F4]" : past ? "text-slate-500 dark:text-slate-400" : "text-slate-950 dark:text-white")}>
          {item.start_time}
        </p>
        {end && <p className="fsy-figure text-xs text-slate-600 dark:text-slate-400">{end}</p>}
      </div>
      <span
        aria-hidden
        className={cn(
          "absolute left-[3.6rem] top-[1.15rem] -translate-x-1/2 rounded-full ring-4 ring-[#FAF8F5] dark:ring-slate-950",
          live ? "h-3.5 w-3.5 bg-[#007DA5] dark:bg-[#7DE3F4]" : cn("h-2.5 w-2.5", look.bar)
        )}
      />
      <div
        className={cn(
          "relative overflow-hidden rounded-3xl border transition-colors",
          live
            ? "border-transparent bg-gradient-to-br from-[#007DA5] to-[#005E7C] text-white shadow-lg shadow-[#007DA5]/20"
            : staff
              ? "border-dashed border-slate-300 bg-white/70 dark:border-slate-700 dark:bg-slate-900/60"
              : "border-slate-200/80 bg-white shadow-sm shadow-slate-900/5 dark:border-slate-800 dark:bg-slate-900",
          past && !live && "opacity-60"
        )}
      >
        {!live && !staff && <span aria-hidden className={cn("absolute inset-y-0 left-0 w-1.5", look.bar)} />}
        <div className={cn("flex items-start gap-3 p-4", !live && !staff && "pl-5")}>
          {!staff && (
            <span
              aria-hidden
              className={cn("flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl", live ? "bg-white/15 text-[#FFE48A]" : look.chip)}
            >
              <Icon className="h-5 w-5" strokeWidth={2.2} />
            </span>
          )}
          <div className="min-w-0 flex-1">
            {live && (
              <p className="mb-1 inline-flex items-center gap-1.5 rounded-full bg-[#FFE48A] px-2.5 py-0.5 text-xs font-bold text-slate-950">
                <span className="relative flex h-2 w-2">
                  <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-[#FC4E6D] opacity-75 motion-reduce:hidden" />
                  <span className="relative inline-flex h-2 w-2 rounded-full bg-[#FC4E6D]" />
                </span>
                Acontecendo agora
              </p>
            )}
            <h3 className={cn("text-[17px] font-semibold leading-snug", live ? "text-white" : staff ? "text-slate-800 dark:text-slate-200" : "text-slate-950 dark:text-white")}>{item.title}</h3>
            <p className={cn("mt-2 flex flex-wrap items-center gap-x-2 gap-y-1.5 text-[13px]", live ? "text-white/90" : "text-slate-600 dark:text-slate-300")}>
              <span className={cn("inline-flex items-center gap-1 rounded-full px-2.5 py-0.5 font-semibold", live ? "bg-white/15 text-white" : look.tag)}>
                {staff && <Lock className="h-3 w-3" aria-hidden />}
                {staff ? "Só equipe" : item.category}
              </span>
              {duration && (
                <span className="fsy-figure inline-flex items-center gap-1">
                  <Clock className="h-3.5 w-3.5" aria-hidden /> {duration}
                </span>
              )}
              {item.location && (
                <span className="inline-flex items-center gap-1">
                  <MapPin className="h-3.5 w-3.5" aria-hidden /> {item.location}
                </span>
              )}
            </p>
          </div>
          {item.description && (
            <button
              type="button"
              onClick={() => setOpen((o) => !o)}
              aria-expanded={open}
              aria-label={open ? "Esconder detalhes" : "Ver detalhes"}
              className={cn("-mr-1.5 -mt-1 flex h-11 w-11 shrink-0 items-center justify-center rounded-full transition-colors", live ? "hover:bg-white/10" : "text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800")}
            >
              <ChevronDown className={cn("h-5 w-5 transition-transform duration-200", open && "rotate-180")} />
            </button>
          )}
        </div>
        <AnimatePresence initial={false}>
          {open && item.description && (
            <motion.p
              initial={{ height: 0, opacity: 0 }}
              animate={{ height: "auto", opacity: 1 }}
              exit={{ height: 0, opacity: 0 }}
              transition={{ duration: 0.22, ease: [0.16, 1, 0.3, 1] }}
              className={cn("overflow-hidden text-[15px] leading-relaxed", live ? "text-white/90" : "text-slate-700 dark:text-slate-200")}
            >
              <span className={cn("block px-4 pb-4", !live && !staff && "pl-5")}>{item.description}</span>
            </motion.p>
          )}
        </AnimatePresence>
        {live && (
          <div className="h-1.5 bg-white/15" role="progressbar" aria-label="Andamento da atividade" aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(progress * 100)}>
            <div className="h-full rounded-r-full bg-[#FFE48A]" style={{ width: `${Math.round(progress * 100)}%` }} />
          </div>
        )}
      </div>
    </li>
  );
}

function ScheduleContent() {
  const params = useSearchParams();
  const { profile } = useProfile();
  const reduce = useReducedMotion();
  const isStaff = Boolean(profile && profile.role !== "jovem");
  const dayKeys = useMemo(() => (isStaff ? ["dia0", "dia1", "dia2", "dia3", "dia4", "dia5"] : ["dia1", "dia2", "dia3", "dia4", "dia5"]), [isStaff]);

  const [items, setItems] = useState<ScheduleItem[] | null>(null);
  const [now, setNow] = useState(() => new Date());
  const clock = eventClock(now);
  const todayKey = Object.keys(DAY_DATES).find((k) => DAY_DATES[k] === clock.today);
  const [chosenDay, setDay] = useState<string>(() => {
    const requested = params.get("dia");
    if (requested && DAY_DATES[requested]) return requested;
    return todayKey && todayKey !== "dia0" ? todayKey : "dia1";
  });
  const scrolled = useRef(false);

  useEffect(() => {
    const id = setInterval(() => setNow(new Date()), 30_000);
    return () => clearInterval(id);
  }, []);

  useEffect(() => {
    const controller = new AbortController();
    getSchedule(undefined, controller.signal)
      .then(({ data }) => setItems(data))
      .catch(() => setItems([]));
    return () => controller.abort();
  }, []);

  // Dia zero é só da equipe.
  const day = !isStaff && chosenDay === "dia0" ? "dia1" : chosenDay;

  const dayItems = useMemo(
    () => scheduleVisibleTo(profile?.role ?? "jovem", items ?? []).filter((i) => i.day === day).sort((a, b) => a.start_time.localeCompare(b.start_time)),
    [items, day, profile?.role]
  );
  const isToday = DAY_DATES[day] === clock.today;

  // Abre na atividade pedida pelo link (#atividade-…) ou na que está acontecendo.
  useEffect(() => {
    if (!items || scrolled.current) return;
    scrolled.current = true;
    const target =
      (window.location.hash && document.querySelector(window.location.hash)) ||
      (isToday && dayItems.find((i) => effectiveEndTime(i, dayItems) > clock.now) && document.getElementById(`atividade-${dayItems.find((i) => effectiveEndTime(i, dayItems) > clock.now)!.id}`));
    if (target instanceof HTMLElement) target.scrollIntoView({ block: "center", behavior: reduce ? "auto" : "smooth" });
  }, [items, dayItems, isToday, clock.now, reduce]);

  const meta = OFFICIAL_FSY_SCHEDULE[day];

  return (
    <main className="mx-auto max-w-2xl px-4 pt-6">
      <h1 className="font-heading text-3xl font-bold text-slate-950 dark:text-white">Agenda</h1>

      <div className="sticky top-14 z-30 -mx-4 mt-4 px-4 py-2">
        <div role="tablist" aria-label="Dias do evento" className="flex gap-1 overflow-x-auto rounded-3xl border border-slate-200/80 bg-white/90 p-1.5 shadow-sm shadow-slate-900/5 no-scrollbar backdrop-blur-md dark:border-slate-800 dark:bg-slate-900/90">
        {dayKeys.map((key) => {
          const selected = key === day;
          const [, , dd] = DAY_DATES[key].split("-");
          return (
            <button
              key={key}
              type="button"
              role="tab"
              aria-selected={selected}
              onClick={() => setDay(key)}
              className={cn(
                "relative flex min-h-14 min-w-14 flex-1 flex-col items-center justify-center rounded-2xl px-2 transition-colors",
                selected ? "text-slate-950" : "text-slate-600 hover:bg-slate-900/5 dark:text-slate-300 dark:hover:bg-white/10"
              )}
            >
              {selected && (
                <motion.span layoutId="agenda-day" className="absolute inset-0 rounded-2xl bg-[#FFE48A]" transition={reduce ? { duration: 0 } : { type: "spring", stiffness: 500, damping: 42 }} />
              )}
              <span className="relative text-xs font-medium">{WEEKDAY[key]}</span>
              <span className="fsy-figure relative text-lg font-semibold leading-tight">{dd}</span>
              {DAY_DATES[key] === clock.today && <span className="relative mt-0.5 h-1 w-1 rounded-full bg-[#FC4E6D]" aria-label="Hoje" />}
            </button>
          );
        })}
        </div>
      </div>

      {meta && (
        <section className="relative mt-3 overflow-hidden rounded-3xl bg-gradient-to-br from-[#007DA5] to-[#005E7C] px-5 py-5 text-white shadow-lg shadow-[#007DA5]/15">
          {/* Arco do sistema gráfico 2027, o mesmo do Início. */}
          <svg aria-hidden viewBox="0 0 200 240" className="pointer-events-none absolute -right-6 -top-4 h-[150%] w-auto opacity-[0.16]">
            <path d="M20 240V100a80 80 0 0 1 160 0v140" fill="none" stroke="#FFE48A" strokeWidth="14" />
            <path d="M52 240V104a48 48 0 0 1 96 0v136" fill="none" stroke="#7DE3F4" strokeWidth="8" />
          </svg>
          <p className="relative text-sm font-medium text-white/85">
            {WEEKDAY_FULL[day]}, {Number(DAY_DATES[day].slice(8))} de fevereiro{isToday ? " · hoje" : ""}
          </p>
          <h2 className="relative mt-1 font-heading text-2xl font-bold leading-tight text-white">{meta.label.replace(/^.*?—\s*/, "")}</h2>
          <div className="relative mt-3 flex flex-wrap gap-2 text-[13px] font-semibold">
            {meta.dressCode && (
              <span className="inline-flex items-center gap-1.5 rounded-full bg-white/15 px-3 py-1">
                <Shirt className="h-4 w-4" aria-hidden /> {meta.dressCode}
              </span>
            )}
            {items !== null && dayItems.length > 0 && (
              <span className="fsy-figure inline-flex items-center gap-1.5 rounded-full bg-white/15 px-3 py-1">
                <CalendarDays className="h-4 w-4" aria-hidden /> {dayItems.length} {dayItems.length === 1 ? "atividade" : "atividades"}
              </span>
            )}
          </div>
        </section>
      )}

      {items === null ? (
        <div className="mt-5 space-y-3">{[0, 1, 2, 3].map((i) => <div key={i} className="ml-[4.25rem] h-20 animate-pulse rounded-3xl bg-slate-200/70 dark:bg-slate-800" />)}</div>
      ) : dayItems.length === 0 ? (
        <p className="mt-6 rounded-2xl bg-white px-5 py-8 text-center text-[15px] text-slate-600 dark:bg-slate-900 dark:text-slate-300">A programação deste dia ainda não foi publicada.</p>
      ) : (
        <ol className="relative mt-5 space-y-3 before:absolute before:bottom-6 before:left-[3.6rem] before:top-5 before:w-0.5 before:-translate-x-1/2 before:rounded-full before:bg-slate-200 dark:before:bg-slate-800">
          {dayItems.map((item) => {
            const end = effectiveEndTime(item, dayItems);
            const live = isToday && item.start_time <= clock.now && end > clock.now;
            const past = DAY_DATES[day] < clock.today || (isToday && end <= clock.now);
            const span = toMinutes(end) - toMinutes(item.start_time);
            const progress = live && span > 0 ? Math.min(1, Math.max(0, (toMinutes(clock.now) - toMinutes(item.start_time)) / span)) : 0;
            return <Activity key={item.id} item={item} live={live} past={past} progress={progress} />;
          })}
        </ol>
      )}
    </main>
  );
}

export default function SchedulePage() {
  return (
    <div className="min-h-screen pb-28 md:pb-12">
      <Header />
      <Suspense fallback={null}>
        <ScheduleContent />
      </Suspense>
    </div>
  );
}
