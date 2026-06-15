<script setup lang="ts">
// 基线测 / 复测（§11）：首测限时产出仅评分不教学 → 定初始档；满 4 周或 8 次复测，盲评逐维差值。
import { onMounted, ref } from 'vue';
import * as api from '@/api';

const tab = ref<'baseline' | 'retest'>('baseline');
const topic = ref('');
const artifact = ref('');
const busy = ref(false);

const baselineResult = ref<api.BaselineResult | null>(null);
const eligibility = ref<api.RetestEligibility | null>(null);
const retestResult = ref<api.RetestResult | null>(null);

const levelLabel: Record<string, string> = {
  L1: 'L1 全扶',
  L2: 'L2 半扶',
  L3: 'L3 放手',
};

onMounted(async () => {
  eligibility.value = await api.retestEligibility();
});

async function doBaseline() {
  if (!artifact.value.trim()) return uni.showToast({ title: '请填写产物', icon: 'none' });
  busy.value = true;
  try {
    baselineResult.value = await api.baseline(topic.value.trim(), artifact.value.trim());
    eligibility.value = await api.retestEligibility();
  } finally {
    busy.value = false;
  }
}

async function doRetest() {
  if (!artifact.value.trim()) return uni.showToast({ title: '请填写产物', icon: 'none' });
  busy.value = true;
  try {
    retestResult.value = await api.retest(topic.value.trim(), artifact.value.trim());
  } finally {
    busy.value = false;
  }
}

function diffText(v: number) {
  return v > 0 ? '+' + v : '' + v;
}
</script>

<template>
  <view class="page">
    <view class="tabs">
      <text class="tab" :class="{ on: tab === 'baseline' }" @click="tab = 'baseline'">基线测</text>
      <text class="tab" :class="{ on: tab === 'retest' }" @click="tab = 'retest'">复测</text>
    </view>

    <!-- 基线测 -->
    <view v-if="tab === 'baseline'" class="card">
      <text class="h">📝 基线测</text>
      <text class="tip">
        首次使用做基线测：限时产出，仅评分不教学，结果直接设定起始脚手架档位（基线不可重做防刷）。
      </text>
      <input v-model="topic" class="inp" placeholder="议题（如：如何提升团队交付效率）" />
      <textarea v-model="artifact" class="ta" placeholder="把你对这个议题的完整产出写在这里…" />
      <button class="btn" :disabled="busy" @click="doBaseline">提交基线测</button>

      <view v-if="baselineResult" class="result">
        <text class="rh">起始档位：{{ levelLabel[baselineResult.scaffoldAssigned] || baselineResult.scaffoldAssigned }}</text>
        <text class="note">{{ baselineResult.note }}</text>
        <text class="meta">
          深度 {{ baselineResult.assessment.depth.total }} 分 ·
          结论先行度 {{ baselineResult.assessment.structure.leadConclusionRatio }}
        </text>
      </view>
    </view>

    <!-- 复测 -->
    <view v-else class="card">
      <text class="h">🔁 复测</text>
      <view v-if="eligibility" class="elig">
        <text :class="eligibility.eligible ? 'ok' : 'dim'">
          {{ eligibility.eligible ? '✓ 已达复测条件' : '尚未达复测条件' }}
        </text>
        <text v-if="eligibility.reason" class="meta">{{ eligibility.reason }}</text>
        <text v-else class="meta">
          已训练 {{ eligibility.trainSessions }}/{{ eligibility.needSessions }} 次 ·
          {{ eligibility.weeksSinceBaseline }}/{{ eligibility.needWeeks }} 周（先到为准）
        </text>
      </view>
      <text class="tip">同口径盲评，输出「你的进步在哪一维」。</text>
      <input v-model="topic" class="inp" placeholder="议题" />
      <textarea v-model="artifact" class="ta" placeholder="复测产物…" />
      <button class="btn" :disabled="busy || !eligibility?.eligible" @click="doRetest">提交复测</button>

      <view v-if="retestResult" class="result">
        <text class="rh">你的进步</text>
        <view class="drow"><text class="dl">深度总分</text><text class="dv" :class="{ up: retestResult.diff.depthTotal > 0 }">{{ diffText(retestResult.diff.depthTotal) }}</text></view>
        <view class="drow"><text class="dl">结论先行度</text><text class="dv" :class="{ up: retestResult.diff.leadConclusionRatio > 0 }">{{ diffText(retestResult.diff.leadConclusionRatio) }}</text></view>
        <view class="drow"><text class="dl">含事实比</text><text class="dv" :class="{ up: retestResult.diff.factRatio > 0 }">{{ diffText(retestResult.diff.factRatio) }}</text></view>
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
.tabs {
  display: flex;
  gap: 16rpx;
}
.tab {
  flex: 1;
  text-align: center;
  font-size: 26rpx;
  color: $mf-text-dim;
  border: 1rpx solid $mf-border;
  border-radius: 12rpx;
  padding: 14rpx;
}
.tab.on {
  color: #fff;
  background: $mf-violet-deep;
  border-color: $mf-violet-deep;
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
.tip {
  font-size: 22rpx;
  color: $mf-text-dim;
  line-height: 1.6;
}
.inp {
  background: $mf-surface-2;
  border-radius: 12rpx;
  padding: 18rpx;
  font-size: 24rpx;
  color: $mf-text;
}
.ta {
  width: 100%;
  min-height: 200rpx;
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
.btn[disabled] {
  opacity: 0.5;
}
.elig {
  display: flex;
  flex-direction: column;
  gap: 6rpx;
  background: $mf-surface-2;
  border-radius: 12rpx;
  padding: 16rpx;
}
.ok {
  color: $mf-success;
  font-size: 24rpx;
}
.dim {
  color: $mf-text-dim;
  font-size: 24rpx;
}
.result {
  background: $mf-surface-2;
  border-radius: 12rpx;
  padding: 18rpx;
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}
.rh {
  font-size: 26rpx;
  font-weight: 600;
  color: $mf-violet;
}
.note {
  font-size: 23rpx;
  color: $mf-text;
}
.meta {
  font-size: 20rpx;
  color: $mf-text-dim;
}
.drow {
  display: flex;
  justify-content: space-between;
}
.dl {
  font-size: 23rpx;
  color: $mf-text-dim;
}
.dv {
  font-size: 24rpx;
  font-weight: 600;
  color: $mf-text-dim;
}
.dv.up {
  color: $mf-success;
}
</style>
