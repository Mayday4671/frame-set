<script setup lang="ts">
/** 展示站点使用说明与内容声明。 */
import { ArrowUpRight, KeyRound, LayoutGrid, ShieldCheck, Sparkles } from '@lucide/vue'

useSeoMeta({ title: '使用说明与免责声明' })
</script>

<template>
  <article class="grid gap-4 lg:grid-cols-2 lg:gap-5">
    <h1 class="sr-only">使用说明与免责声明</h1>

    <UiCard class="flex flex-col gap-4 p-5 sm:p-6">
      <h2 class="flex items-center gap-3 font-semibold">
        <LayoutGrid class="size-9 shrink-0 rounded-md bg-accent p-2 text-primary" aria-hidden="true" />
        浏览与收藏
      </h2>
      <p class="max-w-prose text-sm leading-relaxed text-muted-foreground">
        在「图库总览」搜索图片与提示词。打开作品可以查看提示词原文、已有的中文译文，以及来源与署名。收藏后可从「我的收藏」查看和移除。
      </p>
      <div class="mt-auto flex flex-wrap gap-2 pt-1">
        <UiButton to="/" variant="outline" size="sm">图库总览 <ArrowUpRight aria-hidden="true" /></UiButton>
        <UiButton to="/favorites" variant="outline" size="sm">我的收藏 <ArrowUpRight aria-hidden="true" /></UiButton>
      </div>
    </UiCard>

    <UiCard class="flex flex-col gap-4 p-5 sm:p-6">
      <h2 class="flex items-center gap-3 font-semibold">
        <Sparkles class="size-9 shrink-0 rounded-md bg-accent p-2 text-primary" aria-hidden="true" />
        组合角色参考图
      </h2>
      <p class="max-w-prose text-sm leading-relaxed text-muted-foreground">
        在三个参考图库挑选动作、服装和人像，加入 AI 角色合成台。确认提示词后可直接生成角色图，也可以复制配方到自己的生图工具。
      </p>
      <div class="mt-auto pt-1">
        <UiButton :to="referenceStudioLink.to" variant="outline" size="sm">
          {{ referenceStudioLink.label }} <ArrowUpRight aria-hidden="true" />
        </UiButton>
      </div>
    </UiCard>

    <UiCard class="flex flex-col gap-4 p-5 sm:p-6">
      <h2 class="flex items-center gap-3 font-semibold">
        <KeyRound class="size-9 shrink-0 rounded-md bg-accent p-2 text-primary" aria-hidden="true" />
        接口设置
      </h2>
      <p class="max-w-prose text-sm leading-relaxed text-muted-foreground">
        选择服务商并保存模型或本地工作流。生成时，选中的参考图和提示词会发送到该接口。
      </p>
      <div class="mt-auto pt-1">
        <UiButton to="/api-settings" variant="outline" size="sm">API 接口配置 <ArrowUpRight aria-hidden="true" /></UiButton>
      </div>
    </UiCard>

    <UiCard class="flex flex-col gap-4 p-5 sm:p-6">
      <h2 class="flex items-center gap-3 font-semibold">
        <ShieldCheck class="size-9 shrink-0 rounded-md bg-accent p-2 text-primary" aria-hidden="true" />
        素材授权与免责声明
      </h2>
      <div class="max-w-prose space-y-2 text-sm leading-relaxed text-muted-foreground">
        <p>图库素材供创作参考。转载、改编或商用前，请以原来源的授权条款为准，并按条款保留署名。授权缺失或有冲突时，请向权利方核实。</p>
        <p>使用外部生成服务时，请同时遵守服务商的使用条款。发现署名、授权或内容问题，可从对应作品详情提交反馈。</p>
      </div>
    </UiCard>
  </article>
</template>
