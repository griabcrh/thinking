<script setup lang="ts">
// 归档 / 历史（§3.4/§3.6）：训练历史列表 → 回看详情 → 穿透分析(SSE) / 迁移回填。
import { onMounted, ref } from 'vue';
import * as api from '@/api';
import { useStream } from '@/api/useStream';

const sessions = ref<api.Session[]>([]);
const active = ref<api.Session | null>(null);
const insightText = ref('');
const insightStreaming = ref(false);
const feedback = ref('');
const transferArtifact = ref('');
const transferDone = ref<api.TransferRecord | null>(null);
const busy = ref(false);

const modeLabel: Record<string, string> = {
  scenario: '场景训练',
  role_view: '角色视角',
  ppt: 'PPT 输出',
  insight: '穿透分析',
};

onMounted(async () => {
  sessions.value = await api.mySessions();
});

function genKey() {
  return 'ins-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8);
}

async function open(s: api.Session) {
  active.value = await api.getSession(s.id);
  insightText.value = '';
  feedback.value = '';
  transferArtifact.value = '';
  transferDone.value = null;
}

function runInsight() {
  if (!active.value) return;
  insightText.value = '';
  insightStreaming.value = true;
  useStream(
    `/api/sessions/${active.value.id}/insight`,
    { idempotencyKey: genKey() },
    {
      onEvent: (e) => {
        if (e.event === 'token') insightText.value += e.data;
      },
      onDone: () => {
        insightStreaming.value = false;
      },
      onError: () => {
        insightStreaming.value = false;
      },
    }
  );
}

async function submitTransfer() {
  if (!active.value || !feedback.value.trim()) {
    return uni.showToast({ title: '请至少填一句感受', icon: 'none' });
  }
  busy.value = true;
  try {
    transferDone.value = await api.submitTransfer(
      active.value.id,
      feedback.value.trim(),
      transferArtifact.value.trim() || undefined
    );
    uni.showToast({ title: '已回填', icon: 'success' });
  } finally {
    busy.value = false;
  }
}

function tierLabel(t: string | null) {
  return api.tierLabel(t);
}
</script>

<template>
  <view class="page">
    <!-- 列表 -->
    <view v-if="!active" class="card">
      <text class="h">🗄️ 训练历史</text>
      <view v-if="!sessions.length" class="tip">还没有会话记录。</view>
      <view v-for="s in sessions" :key="s.id" class="srow" @click="open(s)">
        <view class="sleft">
          <text class="sm">{{ modeLabel[s.mode] || s.mode }}</text>
          <text class="ss">{{ s.scenarioCode || s.personaCode || s.topic || '—' }}</text>
        </view>
        <view class="sright">
          <text class="status" :class="s.status">{{ s.status === 'closed' ? '已归档' : '进行中' }}</text>
          <text v-if="s.depthTotal" class="dep">{{ s.depthTotal }} · {{ tierLabel(s.depthTier) }}</text>
        </view>
      </view>
    </view>

    <!-- 详情 -->
    <view v-else>
      <text class="back" @click="active = null">‹ 返回列表</text>
      <view class="card">
        <text class="h">{{ modeLabel[active.mode] || active.mode }}</text>
        <view class="meta">
          <text>场景：{{ active.scenarioCode || '—' }}</text>
          <text>框架：{{ active.frameworkCode || '—' }}</text>
          <text>当前步：{{ active.step || '—' }}</text>
          <text>档位：{{ active.scaffoldLevel }}</text>
          <text>深度：{{ active.depthTotal }} · {{ tierLabel(active.depthTier) }}</text>
          <text>追问轮次：{{ active.turnCount }}</text>
        </view>
        <view v-if="active.rawDump" class="dump">
          <text class="dl">② 倒出的想法</text>
          <text class="dt">{{ active.rawDump }}</text>
        </view>
      </view>

      <!-- 穿透分析 -->
      <view class="card">
        <text class="h2">🔍 穿透分析（高成本，受配额）</text>
        <button class="btn" :disabled="insightStreaming" @click="runInsight">
          {{ insightStreaming ? '分析中…' : '对本议题做穿透分析' }}
        </button>
        <view v-if="insightText" class="qbox"><text class="q">{{ insightText }}</text></view>
      </view>

      <!-- 迁移回填 -->
      <view class="card">
        <text class="h2">📦 迁移回填（真实任务效果）</text>
        <text class="tip">训练后 3–7 天，回填真实任务的一句感受 + 可选脱敏产物，换迁移分与积分。</text>
        <textarea v-model="feedback" class="ta" placeholder="一句实际效果感受（必填）" />
        <textarea v-model="transferArtifact" class="ta" placeholder="脱敏产物（可选，用于算迁移分）" />
        <button class="btn" :disabled="busy" @click="submitTransfer">提交回填</button>
        <view v-if="transferDone" class="tres">
          <text v-if="transferDone.transferScore !== null" class="ok">迁移分 {{ transferDone.transferScore }} · +{{ transferDone.rewardPoints }} 积分</text>
          <text v-else class="dim">已记录感受 · +{{ transferDone.rewardPoints }} 积分</text>
        </view>
      </view>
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
  font-size: 26rpx;
  font-weight: 600;
  color: $mf-text;
}
.tip {
  font-size: 22rpx;
  color: $mf-text-dim;
  line-height: 1.6;
}
.back {
  font-size: 24rpx;
  color: $mf-violet;
  margin-bottom: 12rpx;
}
.srow {
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-top: 1rpx dashed $mf-border;
  padding: 16rpx 0;
}
.sleft {
  display: flex;
  flex-direction: column;
  gap: 4rpx;
}
.sm {
  font-size: 24rpx;
  color: $mf-text;
}
.ss {
  font-size: 20rpx;
  color: $mf-text-dim;
}
.sright {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 4rpx;
}
.status {
  font-size: 20rpx;
  color: $mf-text-dim;
}
.status.closed {
  color: $mf-success;
}
.dep {
  font-size: 20rpx;
  color: $mf-violet;
}
.meta {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx 24rpx;
  font-size: 22rpx;
  color: $mf-text-dim;
}
.dump {
  background: $mf-surface-2;
  border-radius: 12rpx;
  padding: 16rpx;
  display: flex;
  flex-direction: column;
  gap: 8rpx;
}
.dl {
  font-size: 20rpx;
  color: $mf-violet;
}
.dt {
  font-size: 23rpx;
  color: $mf-text;
  line-height: 1.6;
}
.btn {
  background: $mf-grad-violet;
  color: #fff;
  border-radius: 12rpx;
  font-size: 26rpx;
  font-weight: 600;
  box-shadow: 0 8rpx 22rpx rgba(124, 92, 240, 0.32);
}
.ta {
  width: 100%;
  min-height: 120rpx;
  background: $mf-surface-2;
  border-radius: 12rpx;
  padding: 18rpx;
  font-size: 24rpx;
  color: $mf-text;
  box-sizing: border-box;
}
.qbox {
  background: $mf-surface-2;
  border-left: 6rpx solid $mf-violet;
  border-radius: 12rpx;
  padding: 18rpx;
}
.q {
  font-size: 24rpx;
  color: $mf-text;
  line-height: 1.7;
}
.tres .ok {
  color: $mf-success;
  font-size: 23rpx;
}
.tres .dim {
  color: $mf-text-dim;
  font-size: 23rpx;
}
</style>
