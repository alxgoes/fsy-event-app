"use client";

import React, { useState } from "react";
import Image from "next/image";
import { ExternalLink, Heart, ImageOff, Layers, MessageCircle, Play } from "lucide-react";
import { Dialog, DialogContent, DialogTrigger } from "@/components/ui/dialog";
import { OFFICIAL_URL, PostDialogBody } from "@/components/media/InstagramFeed";
import { relativeTime } from "@/lib/ui/relativeTime";
import { cn } from "@/lib/utils";
import type { InstagramPost } from "@/types/instagram";

/** Anel colorido no estilo "stories", com as cores da marca FSY 2027. */
const RING = "bg-gradient-to-tr from-[#FFE48A] via-[#FC4E6D] to-[#007DA5]";
const HANDLE = "fsy_ribeiraopreto";

/** Perfil de quem publicou (o feed pode vir de outra conta da sessão); cai no perfil oficial. */
function profileOf(posts: InstagramPost[]) {
  const handle = posts.find((p) => /^[A-Za-z0-9._]{1,30}$/.test(p.authorHandle))?.authorHandle;
  return handle ? { handle, url: `https://www.instagram.com/${handle}/` } : { handle: HANDLE, url: OFFICIAL_URL };
}

function Thumb({ post, className }: { post: InstagramPost; className?: string }) {
  const [failed, setFailed] = useState(false);
  return (
    <span className={cn("relative block overflow-hidden bg-slate-200 dark:bg-slate-800", className)}>
      {post.imageUrl && !failed ? (
        <Image src={post.imageUrl} alt="" fill unoptimized sizes="(max-width: 640px) 80vw, 320px" className="object-cover" onError={() => setFailed(true)} />
      ) : (
        <span className="absolute inset-0 flex items-center justify-center text-slate-500 dark:text-slate-400">
          <ImageOff className="h-5 w-5" aria-hidden />
        </span>
      )}
    </span>
  );
}

function ProfileAvatar({ size = 40 }: { size?: number }) {
  return (
    <span className={cn("inline-flex shrink-0 rounded-full p-[2px]", RING)} style={{ width: size, height: size }}>
      <span className="flex h-full w-full items-center justify-center overflow-hidden rounded-full bg-white p-[2px] dark:bg-slate-950">
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img src="/icons/icon-192.png" alt="" className="h-full w-full rounded-full object-cover" />
      </span>
    </span>
  );
}

/**
 * Fila de "stories" no topo do Início: o perfil oficial e as publicações mais recentes.
 * Cada bolinha abre a publicação inteira, sem sair do app.
 */
export function InstagramStories({ posts, loading }: { posts: InstagramPost[]; loading: boolean }) {
  if (!loading && posts.length === 0) return null;
  const profile = profileOf(posts);
  return (
    <section aria-label="Novidades do Instagram" className="-mx-4 sm:mx-0">
      <ul className="flex gap-3 overflow-x-auto px-4 pb-1 pt-1 no-scrollbar sm:px-0">
        <li className="shrink-0">
          <a href={profile.url} target="_blank" rel="noopener noreferrer" aria-label={`Seguir @${profile.handle} no Instagram`} className="flex w-[4.75rem] flex-col items-center gap-1.5 rounded-2xl focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[#007DA5]/30">
            <ProfileAvatar size={68} />
            <span className="w-full truncate text-center text-xs font-medium text-slate-700 dark:text-slate-300">Seguir</span>
          </a>
        </li>
        {loading && posts.length === 0
          ? [0, 1, 2, 3].map((i) => (
              <li key={i} className="flex w-[4.75rem] shrink-0 flex-col items-center gap-1.5" aria-hidden>
                <span className="h-[68px] w-[68px] animate-pulse rounded-full bg-slate-200 dark:bg-slate-800" />
                <span className="h-3 w-12 animate-pulse rounded-full bg-slate-200 dark:bg-slate-800" />
              </li>
            ))
          : posts.slice(0, 12).map((post) => (
              <li key={post.id} className="shrink-0">
                <Dialog>
                  <DialogTrigger
                    className="flex w-[4.75rem] flex-col items-center gap-1.5 rounded-2xl transition-transform active:scale-95 focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[#007DA5]/30 motion-reduce:transition-none"
                  >
                    <span className={cn("rounded-full p-[3px]", RING)}>
                      <span className="block rounded-full bg-[#FAF8F5] p-[2px] dark:bg-slate-950">
                        <Thumb post={post} className="h-[58px] w-[58px] rounded-full" />
                      </span>
                    </span>
                    <span className="w-full truncate text-center text-xs font-medium text-slate-700 dark:text-slate-300">
                      {/* Nome acessível inclui o texto visível (a data), como pede o WCAG 2.5.3. */}
                      <span className="sr-only">Ver publicação de @{post.authorHandle}, </span>
                      {post.publishedAt ? relativeTime(post.publishedAt) : "Novo"}
                    </span>
                  </DialogTrigger>
                  <DialogContent className="max-h-[90dvh] overflow-y-auto rounded-2xl sm:max-w-2xl motion-reduce:animate-none">
                    <PostDialogBody post={post} />
                  </DialogContent>
                </Dialog>
              </li>
            ))}
      </ul>
    </section>
  );
}

function MediaBadge({ type }: { type: InstagramPost["mediaType"] }) {
  if (type === "IMAGE") return null;
  const Icon = type === "VIDEO" ? Play : Layers;
  return (
    <span className="absolute right-2.5 top-2.5 flex h-8 w-8 items-center justify-center rounded-full bg-slate-950/55 text-white backdrop-blur-sm">
      <Icon className="h-4 w-4" aria-hidden />
      <span className="sr-only">{type === "VIDEO" ? "Vídeo" : "Várias fotos"}</span>
    </span>
  );
}

function FeedPost({ post }: { post: InstagramPost }) {
  const url = post.postUrl || OFFICIAL_URL;
  return (
    <article className="flex w-[82%] max-w-[20rem] shrink-0 snap-start flex-col overflow-hidden rounded-3xl border border-slate-200/80 bg-white shadow-sm shadow-slate-900/5 dark:border-slate-800 dark:bg-slate-900 sm:w-72">
      <header className="flex items-center gap-2.5 px-3.5 py-3">
        <ProfileAvatar size={36} />
        <span className="min-w-0 flex-1 leading-tight">
          <span className="block truncate text-sm font-semibold text-slate-950 dark:text-white">@{post.authorHandle || HANDLE}</span>
          {post.publishedAt && <span className="block text-xs text-slate-600 dark:text-slate-400">{relativeTime(post.publishedAt)}</span>}
        </span>
      </header>
      <Dialog>
        <DialogTrigger aria-label={`Ampliar publicação de @${post.authorHandle}`} className="relative block focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-inset focus-visible:ring-[#007DA5]/40">
          <Thumb post={post} className="aspect-square w-full" />
          <MediaBadge type={post.mediaType} />
        </DialogTrigger>
        <DialogContent className="max-h-[90dvh] overflow-y-auto rounded-2xl sm:max-w-2xl motion-reduce:animate-none">
          <PostDialogBody post={post} />
        </DialogContent>
      </Dialog>
      <div className="flex items-center gap-1 px-1.5 pt-1">
        <a href={url} target="_blank" rel="noopener noreferrer" aria-label="Curtir no Instagram" className="flex h-11 w-11 items-center justify-center rounded-full text-slate-800 transition-colors hover:bg-slate-100 hover:text-[#E11D48] dark:text-slate-100 dark:hover:bg-slate-800">
          <Heart className="h-6 w-6" aria-hidden />
        </a>
        <a href={url} target="_blank" rel="noopener noreferrer" aria-label="Comentar no Instagram" className="flex h-11 w-11 items-center justify-center rounded-full text-slate-800 transition-colors hover:bg-slate-100 dark:text-slate-100 dark:hover:bg-slate-800">
          <MessageCircle className="h-6 w-6" aria-hidden />
        </a>
        <a href={url} target="_blank" rel="noopener noreferrer" className="ml-auto inline-flex min-h-11 items-center gap-1.5 rounded-full px-3 text-sm font-semibold text-[#005E7C] hover:bg-slate-100 dark:text-[#7DE3F4] dark:hover:bg-slate-800">
          Abrir <ExternalLink className="h-4 w-4" aria-hidden />
        </a>
      </div>
      <div className="px-3.5 pb-4">
        <p className="line-clamp-2 break-words text-sm leading-relaxed text-slate-800 [overflow-wrap:anywhere] dark:text-slate-200">
          <span className="font-semibold text-slate-950 dark:text-white">{post.authorHandle || HANDLE}</span> {post.caption || "Publicação sem legenda."}
        </p>
      </div>
    </article>
  );
}

/** Carrossel de publicações no Início, com cara de rede social. */
export function InstagramHomeFeed({ posts, loading, failed, retry }: { posts: InstagramPost[]; loading: boolean; failed: boolean; retry: () => void }) {
  const profile = profileOf(posts);
  return (
    <section aria-label="Publicações do Instagram">
      <div className="mb-3 flex items-center justify-between gap-3">
        <div className="min-w-0">
          <h2 className="font-heading text-xl font-bold text-slate-950 dark:text-white">No Instagram</h2>
          <p className="truncate text-sm text-slate-600 dark:text-slate-300">@{profile.handle}</p>
        </div>
        <a
          href={profile.url}
          target="_blank"
          rel="noopener noreferrer"
          className="inline-flex min-h-11 shrink-0 items-center gap-2 rounded-full bg-gradient-to-r from-[#E11D48] to-[#BE185D] px-4 text-sm font-bold text-white shadow-sm transition-transform active:scale-95 motion-reduce:transition-none"
        >
          Seguir
          <span className="sr-only"> @{profile.handle} no Instagram</span>
        </a>
      </div>
      {failed ? (
        <div className="rounded-3xl border border-slate-200/80 bg-white p-5 text-[15px] text-slate-700 dark:border-slate-800 dark:bg-slate-900 dark:text-slate-200">
          Não deu para carregar as publicações agora.{" "}
          <button type="button" onClick={retry} className="min-h-11 font-semibold text-[#005E7C] underline underline-offset-4 dark:text-[#7DE3F4]">
            Tentar de novo
          </button>
        </div>
      ) : (
        <div className="-mx-4 flex snap-x snap-mandatory gap-3 overflow-x-auto px-4 pb-2 no-scrollbar sm:mx-0 sm:px-0">
          {loading && posts.length === 0
            ? [0, 1, 2].map((i) => <div key={i} className="h-[26rem] w-[82%] max-w-[20rem] shrink-0 animate-pulse rounded-3xl bg-slate-200/70 dark:bg-slate-800 sm:w-72" />)
            : posts.slice(0, 8).map((post) => <FeedPost key={post.id} post={post} />)}
          {!loading && posts.length === 0 && (
            <a href={profile.url} target="_blank" rel="noopener noreferrer" className="flex min-h-32 w-full items-center justify-center rounded-3xl border border-dashed border-slate-300 p-5 text-center text-[15px] font-medium text-slate-700 dark:border-slate-700 dark:text-slate-200">
              As novidades ficam no perfil oficial @{profile.handle}
            </a>
          )}
        </div>
      )}
    </section>
  );
}
