<script setup lang="ts">
// PPT 结构输出（§14）：建 ppt 会话 → 倒入结构化要点(rawDump) → SSE 生成大纲 → 导出 Markdown 复制。
import { onMounted, ref } from 'vue';
import * as api from '@/api';
import { useStream } from '@/api/useStream';

const scenarios = ref<api.Scenario[]>([]);
const picked = ref('work_report');
const structured = ref('');
const outline = ref<api.PptOutline | null>(null);
const busy = ref(false);

const rules = [
  '一页只答一个问题',
  '标题 = 结论句（非名词短语）',
  '内容 = 论据（数据/事实）',
];

onMounted(async () => {
  scenarios.value = await api.getScenarios();
});

function genKey() {
  return 'ppt-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8);
}

async function gen() {
  busy.value = true;
  outline.value = null;
  try {
    const s = await api.createSession({ mode: 'ppt', scenarioCode: picked.value });
    // 结构化要点作为 rawDump 喂给生成（StreamFlows.pptOutline 读 session.rawDump）。
    if (structured.value.trim()) await api.saveDump(s.id, structured.value.trim());
    useStream(
      `/api/sessions/${s.id}/ppt/outline`,
      { idempotencyKey: genKey() },
      {
        onEvent: (e) => {
          if (e.event === 'outline') outline.value = e.data;
        },
        onDone: () => {
          busy.value = false;
        },
        onError: () => {
          busy.value = false;
        },
      }
    );
  } catch {
    busy.value = false;
  }
}

async function exportMd() {
  if (!outline.value) return;
  const md = await api.exportPpt(outline.value.id, 'markdown');
  uni.setClipboardData({
    data: md,
    success: () => uni.showToast({ title: '已复制 Markdown', icon: 'success' }),
  });
}
</script>

<template>
  <view class="page">
    <view class="card rules">
      <text class="h">📑 PPT 三条思维约束</text>
      <text v-for="(r, i) in rules" :key="i" class="rule">{{ i + 1 }}. {{ r }}</text>
    </view>
    <view class="card">
      <view class="ss">
        <text
          v-for="s in scenarios"
          :key="s.code"
          class="chip"
          :class="{ on: picked === s.code }"
          @click="picked = s.code"
          >{{ s.icon }} {{ s.name }}</text
        >
      </view>
      <textarea v-model="structured" class="ta" placeholder="粘贴你的结构化要点（可留空用示例）" />
      <button class="btn" :disabled="busy" @click="gen">生成 PPT 大纲</button>
    </view>
    <view v-if="outline" class="card">
      <view class="slides">
        <view v-for="(s, i) in outline.slides" :key="i" class="slide">
          <text class="st">
            {{ i + 1 }}. {{ s.title }}
            <text v-if="s.rewritten" class="rw">（已改写为结论句）</text>
          </text>
          <text v-for="(p, j) in s.points" :key="j" class="sp">· {{ p }}</text>
          <text v-if="s.note" class="note">旁注：{{ s.note }}</text>
        </view>
      </view>
      <text class="meta">
        结论先行度 {{ outline.leadConclusionRatio }} ·
        论据 {{ outline.evidenceCount }} 条 ·
        含事实比 {{ outline.factRatio }}
      </text>
      <button class="btn ghost" @click="exportMd">导出 / 复制 Markdown</button>
    </view>
  </view>
</template>

<style lang="scss" scoped>
.page {
  padding: 24rpx;
  display: flex;
  flex-direction: column;
  gap: 20rpx;
}
.card {
  background: $mf-grad-surface;
  border: 1rpx solid $mf-border-soft;
  border-radius: $mf-radius;
  padding: 28rpx;
  display: flex;
  flex-direction: column;
  gap: 14rpx;
  box-shadow: $mf-shadow;
}
.h {
  font-size: 28rpx;
  font-weight: 700;
  color: $mf-text;
}
.rule {
  font-size: 24rpx;
  color: $mf-violet;
}
.ss {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx;
}
.chip {
  font-size: 22rpx;
  color: $mf-text-dim;
  border: 1rpx solid $mf-border;
  border-radius: 999rpx;
  padding: 8rpx 18rpx;
}
.chip.on {
  color: $mf-violet;
  border-color: $mf-violet;
}
.ta {
  width: 100%;
  min-height: 150rpx;
  background: $mf-surface-2;
  border-radius: 12rpx;
  padding: 18rpx;
  font-size: 24rpx;
  color: $mf-text;
  box-sizing: border-box;
}
.btn {
  background: $mf-grad-violet;
  color: #fff;
  border-radius: 12rpx;
  font-size: 26rpx;
  font-weight: 600;
  box-shadow: 0 8rpx 22rpx rgba(124, 92, 240, 0.32);
}
.btn.ghost {
  background: transparent;
  border: 1rpx solid $mf-border;
  color: $mf-text-dim;
}
.slides {
  display: grid;
  grid-template-columns: 1fr;
  gap: 12rpx;
}
.slide {
  background: $mf-surface-2;
  border-radius: 12rpx;
  padding: 18rpx;
}
.st {
  font-size: 26rpx;
  font-weight: 600;
  color: $mf-text;
}
.rw {
  font-size: 18rpx;
  color: $mf-warn;
  font-weight: 400;
}
.sp {
  display: block;
  font-size: 22rpx;
  color: $mf-text;
  margin-top: 6rpx;
}
.note {
  display: block;
  margin-top: 8rpx;
  font-size: 20rpx;
  color: $mf-text-dim;
}
.meta {
  font-size: 20rpx;
  color: $mf-text-dim;
}

/* —— 桌面端：PPT 大纲分页两列平铺 —— */
/* #ifdef H5 */
@media (min-width: 700px) {
  .slides {
    grid-template-columns: repeat(2, 1fr);
  }
}
/* #endif */
</style>
