<script setup lang="ts">
// 成长系统（§10）：统计 + 5 维雷达（0–100 直采，不二次拍分）+ 历史 + 迁移回填 + 配额 + 档位手调。
import { onMounted, ref } from 'vue';
import * as api from '@/api';

const summary = ref<api.GrowthSummary | null>(null);
const records = ref<api.GrowthRecord[]>([]);
const transfers = ref<api.TransferRecord[]>([]);
const quota = ref<api.QuotaSnapshot | null>(null);
const scenarios = ref<api.Scenario[]>([]);
const scaffolds = ref<Record<string, api.ScaffoldInfo>>({});

const levels = ['L1', 'L2', 'L3'];
const dims: { key: keyof api.Radar; label: string }[] = [
  { key: 'leadConclusionUser', label: '结论先行度' },
  { key: 'evidenceSufficiency', label: '论据充分度' },
  { key: 'penetration', label: '追问穿透度' },
  { key: 'independence', label: '独立完成度' },
  { key: 'roleViewVision', label: '换位视野度' },
];

onMounted(async () => {
  await refresh();
});

async function refresh() {
  const [g, h, t, q, sc] = await Promise.all([
    api.getGrowth(),
    api.getGrowthHistory(),
    api.getTransfers(),
    api.getQuota(),
    api.getScenarios(),
  ]);
  summary.value = g;
  records.value = h;
  transfers.value = t;
  quota.value = q;
  scenarios.value = sc;
  // 拉每个场景当前档位（§9.3 可见性）。
  const infos = await Promise.all(sc.map((s) => api.getScaffold(s.code)));
  const map: Record<string, api.ScaffoldInfo> = {};
  sc.forEach((s, i) => (map[s.code] = infos[i]));
  scaffolds.value = map;
}

function radarVal(k: keyof api.Radar): number {
  const v = summary.value?.radar?.[k] ?? 0;
  return Math.max(0, Math.min(100, Math.round(v)));
}

async function changeLevel(scenarioCode: string, level: string) {
  await api.setScaffold(scenarioCode, level);
  scaffolds.value[scenarioCode] = { ...scaffolds.value[scenarioCode], level };
  uni.showToast({ title: '已切换到 ' + level, icon: 'none' });
}
</script>

<template>
  <view class="page">
    <!-- 统计卡 -->
    <view class="card stats">
      <view class="stat"><text class="n">{{ summary?.trainCount ?? 0 }}</text><text class="l">训练次数</text></view>
      <view class="stat"><text class="n">{{ summary?.avgScore ?? 0 }}</text><text class="l">平均分</text></view>
      <view class="stat"><text class="n">{{ summary?.microCount ?? 0 }}</text><text class="l">微训练</text></view>
    </view>

    <!-- 5 维雷达 -->
    <view class="card">
      <text class="h">5 维思维能力雷达</text>
      <text class="tip">数据来源于训练中客观采集（非二次拍分）。曲线只画「用户产出」分。</text>
      <view class="radar">
        <view v-for="d in dims" :key="d.key" class="row">
          <text class="rl">{{ d.label }}</text>
          <view class="rbar"><view class="rfill" :style="{ width: radarVal(d.key) + '%' }" /></view>
          <text class="rv">{{ radarVal(d.key) }}</text>
        </view>
      </view>
    </view>

    <!-- 各场景档位（手动调档 §9.1） -->
    <view class="card">
      <text class="h">脚手架档位（按场景）</text>
      <text class="tip">系统按熟练度自动调档，你也可手动切换。</text>
      <view v-for="s in scenarios" :key="s.code" class="scrow">
        <text class="sname">{{ s.icon }} {{ s.name }}</text>
        <view class="lvs">
          <text
            v-for="lv in levels"
            :key="lv"
            class="lv"
            :class="{ on: scaffolds[s.code]?.level === lv }"
            @click="changeLevel(s.code, lv)"
            >{{ lv }}</text
          >
        </view>
      </view>
    </view>

    <!-- 配额 -->
    <view v-if="quota" class="card">
      <text class="h">今日配额</text>
      <view class="qrow"><text class="ql">深度追问</text><text class="qv">{{ quota.probeDaily.used }} / {{ quota.probeDaily.limit }}</text></view>
      <view class="qrow"><text class="ql">穿透分析</text><text class="qv">{{ quota.insightDaily.used }} / {{ quota.insightDaily.limit }}</text></view>
      <view class="qrow"><text class="ql">PPT 生成</text><text class="qv">{{ quota.pptDaily.used }} / {{ quota.pptDaily.limit }}</text></view>
    </view>

    <!-- 训练历史 -->
    <view class="card">
      <text class="h">训练记录（{{ records.length }}）</text>
      <view v-if="!records.length" class="tip">还没有记录，去训练吧。</view>
      <view v-for="(r, i) in records" :key="i" class="hrow">
        <text class="hs">{{ r.scenarioCode }}</text>
        <text class="ht" :class="{ micro: r.micro }">{{ r.micro ? '微训练' : r.penetrationBranch }}</text>
        <text class="hv">{{ r.totalScore }} 分</text>
      </view>
    </view>

    <!-- 迁移回填 -->
    <view v-if="transfers.length" class="card">
      <text class="h">迁移回填（真实任务效果）</text>
      <view v-for="(t, i) in transfers" :key="i" class="trow">
        <text class="tf">{{ t.feedback }}</text>
        <text v-if="t.transferScore !== null" class="tscore">迁移分 {{ t.transferScore }}（+{{ t.rewardPoints }}积分）</text>
        <text v-else class="tscore dim">仅感受（+{{ t.rewardPoints }}积分）</text>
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
  box-shadow: $mf-shadow;
}
.stats {
  display: flex;
  gap: 40rpx;
}
.stat {
  display: flex;
  flex-direction: column;
}
.n {
  font-size: 48rpx;
  font-weight: 700;
  color: $mf-violet;
}
.l {
  font-size: 22rpx;
  color: $mf-text-dim;
}
.h {
  font-size: 28rpx;
  font-weight: 700;
  color: $mf-text;
}
.tip {
  display: block;
  margin: 8rpx 0 16rpx;
  font-size: 20rpx;
  color: $mf-text-dim;
}
.row {
  display: flex;
  align-items: center;
  gap: 14rpx;
  margin-bottom: 14rpx;
}
.rl {
  width: 150rpx;
  font-size: 22rpx;
  color: $mf-text;
}
.rbar {
  flex: 1;
  height: 14rpx;
  border-radius: 8rpx;
  background: $mf-border;
  overflow: hidden;
}
.rfill {
  height: 100%;
  border-radius: 8rpx;
  background: $mf-grad-violet;
  transition: width 0.5s ease;
}
.rv {
  width: 50rpx;
  text-align: right;
  font-size: 22rpx;
  color: $mf-text-dim;
}
.scrow {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 14rpx;
}
.sname {
  font-size: 24rpx;
  color: $mf-text;
}
.lvs {
  display: flex;
  gap: 10rpx;
}
.lv {
  font-size: 22rpx;
  color: $mf-text-dim;
  border: 1rpx solid $mf-border;
  border-radius: 8rpx;
  padding: 4rpx 16rpx;
}
.lv.on {
  color: #fff;
  background: $mf-grad-violet;
  border-color: $mf-violet-deep;
  box-shadow: 0 4rpx 14rpx rgba(124, 92, 240, 0.35);
}
.qrow,
.hrow {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12rpx;
}
.ql,
.hs {
  font-size: 23rpx;
  color: $mf-text;
}
.qv,
.hv {
  font-size: 23rpx;
  color: $mf-violet;
}
.ht {
  font-size: 20rpx;
  color: $mf-text-dim;
}
.ht.micro {
  color: $mf-warn;
}
.trow {
  border-top: 1rpx dashed $mf-border;
  padding: 12rpx 0;
  display: flex;
  flex-direction: column;
  gap: 6rpx;
}
.tf {
  font-size: 23rpx;
  color: $mf-text;
}
.tscore {
  font-size: 20rpx;
  color: $mf-success;
}
.tscore.dim {
  color: $mf-text-dim;
}
</style>
