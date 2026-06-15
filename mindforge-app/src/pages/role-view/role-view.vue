<script setup lang="ts">
// 角色视角「先猜后揭晓」（§13）：建 role_view 会话 → 先猜 → SSE 揭晓对比。
// 命中率写入雷达「换位视野度」；未先猜（L1 纯看）不计入（visionCounted=false）。
import { onMounted, ref } from 'vue';
import * as api from '@/api';
import { useStream } from '@/api/useStream';

const personas = ref<api.Persona[]>([]);
const picked = ref('');
const question = ref('一个项目延期了');
const guess = ref('');
const sessionId = ref('');
const result = ref<api.RevealResult | null>(null);
const visionCounted = ref(false);
const busy = ref(false);

onMounted(async () => {
  personas.value = await api.getPersonas();
});

function genKey() {
  return 'rv-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8);
}

// withGuess=false：L1 纯看 AI 分析（不先猜，不计换位视野度）。
async function reveal(withGuess: boolean) {
  if (!picked.value) return uni.showToast({ title: '请选角色', icon: 'none' });
  busy.value = true;
  result.value = null;
  try {
    const s = await api.createSession({
      mode: 'role_view',
      personaCode: picked.value,
      question: question.value,
    });
    sessionId.value = s.id;
    if (withGuess) {
      const guessArr = guess.value.split(/[，,、\s]+/).filter(Boolean);
      if (guessArr.length) await api.saveRoleGuess(s.id, guessArr);
    }
    useStream(
      `/api/sessions/${s.id}/role-view/reveal`,
      { idempotencyKey: genKey() },
      {
        onEvent: (e) => {
          if (e.event === 'reveal') {
            result.value = e.data.reveal;
            visionCounted.value = !!e.data.visionCounted;
          }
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
</script>

<template>
  <view class="page">
    <view class="card">
      <text class="h">🎭 角色视角 · 先猜后揭晓</text>
      <text class="tip">同一问题，不同角色关注点完全不同。先猜再揭晓，练换位思考。</text>
      <input v-model="question" class="inp" placeholder="输入议题" />
      <view class="ps">
        <view
          v-for="p in personas"
          :key="p.code"
          class="p"
          :class="{ on: picked === p.code }"
          @click="picked = p.code"
        >
          <text class="pi">{{ p.icon }}</text>
          <text class="pn">{{ p.name }}</text>
        </view>
      </view>
      <text class="h2">先猜：你认为这个角色会关注什么？</text>
      <input v-model="guess" class="inp" placeholder="用逗号分隔，如：风险评估，成本" />
      <button class="btn" :disabled="busy" @click="reveal(true)">先猜后揭晓（计入换位视野度）</button>
      <button class="btn ghost" :disabled="busy" @click="reveal(false)">直接看分析（不计分）</button>
    </view>

    <view v-if="result" class="card">
      <text v-if="visionCounted" class="h2 ok">换位视野度 {{ Math.round(result.hitRatio * 100) }}%</text>
      <text v-else class="h2">未先猜，本次不计入换位视野度</text>
      <text class="lbl">关注维度：{{ result.revealDims.join('、') }}</text>
      <text class="lbl ok">命中：{{ result.hits.join('、') || '无' }}</text>
      <text class="lbl miss">盲区：{{ result.misses.join('、') || '无' }}</text>
      <text class="ana">{{ result.analysis }}</text>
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
  gap: 16rpx;
  box-shadow: $mf-shadow;
}
.h {
  font-size: 30rpx;
  font-weight: 700;
  color: $mf-text;
}
.h2 {
  font-size: 24rpx;
  color: $mf-text-dim;
}
.h2.ok {
  color: $mf-success;
  font-weight: 600;
}
.tip {
  font-size: 22rpx;
  color: $mf-text-dim;
}
.inp {
  background: $mf-surface-2;
  border-radius: 12rpx;
  padding: 18rpx;
  font-size: 24rpx;
  color: $mf-text;
}
.ps {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 14rpx;
}
.p {
  background: $mf-surface-2;
  border: 2rpx solid $mf-border;
  border-radius: 14rpx;
  padding: 16rpx 8rpx;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6rpx;
  transition: border-color 0.15s ease;
}
.p.on {
  border-color: $mf-violet;
  box-shadow: 0 0 0 3rpx rgba(167, 139, 250, 0.2);
}
.pi {
  font-size: 36rpx;
}
.pn {
  font-size: 20rpx;
  color: $mf-text;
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
.lbl {
  font-size: 24rpx;
  color: $mf-text;
}
.lbl.ok {
  color: $mf-success;
}
.lbl.miss {
  color: $mf-warn;
}
.ana {
  font-size: 22rpx;
  color: $mf-text-dim;
}

/* —— 桌面端：角色卡多列 —— */
/* #ifdef H5 */
@media (min-width: 700px) {
  .ps {
    grid-template-columns: repeat(6, 1fr);
  }
}
/* #endif */
</style>
