// 前端联调验证：用与 mindforge-app 完全相同的请求路径/头/体/SSE 解析，replay 每个页面的流程，
// 校验后端返回结构与前端代码假设一致。node 22 全局 fetch。
const BASE = 'http://localhost:8080';
let pass = 0,
  fail = 0;
const log = (...a) => console.log(...a);
function ok(cond, name, extra = '') {
  if (cond) {
    pass++;
    log(`  ✓ ${name}`);
  } else {
    fail++;
    log(`  ✗ ${name}  ${extra}`);
  }
}

// 等价前端 request：解包 R<T>，注入 X-User-Id。
async function req(path, { method = 'GET', data, userId = 'itest1' } = {}) {
  const opt = {
    method,
    headers: { 'Content-Type': 'application/json', 'X-User-Id': userId },
  };
  // GET 带 data → query（uni.request 行为）
  if (data && method === 'GET') {
    const qs = new URLSearchParams(data).toString();
    path += (path.includes('?') ? '&' : '?') + qs;
  } else if (data) {
    opt.body = JSON.stringify(data);
  }
  const r = await fetch(BASE + path, opt);
  const body = await r.json();
  if (r.status >= 200 && r.status < 300 && body.code === 0) return body.data;
  const err = new Error(body?.msg || 'http ' + r.status);
  err.code = body?.code;
  err.status = r.status;
  throw err;
}

// 等价前端 useStream（H5 SSE）：fetch + 逐帧解析 event/data/id。
async function stream(path, { data, userId = 'itest1', idem } = {}) {
  const headers = { 'Content-Type': 'application/json', 'X-User-Id': userId };
  if (idem) headers['X-Idempotency-Key'] = idem;
  const r = await fetch(BASE + path, {
    method: 'POST',
    headers,
    body: JSON.stringify(data ?? {}),
  });
  if (!r.ok) {
    let msg = 'http ' + r.status;
    try {
      msg = (await r.json())?.msg || msg;
    } catch {}
    const e = new Error(msg);
    e.status = r.status;
    throw e;
  }
  const events = [];
  const reader = r.body.getReader();
  const dec = new TextDecoder();
  let buf = '';
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    buf += dec.decode(value, { stream: true });
    const frames = buf.split('\n\n');
    buf = frames.pop() || '';
    for (const f of frames) {
      let event = 'token',
        dataRaw = '',
        id = 0;
      for (const line of f.split('\n')) {
        if (line.startsWith('event:')) event = line.slice(6).trim();
        else if (line.startsWith('data:')) dataRaw += line.slice(5).trim();
        else if (line.startsWith('id:')) id = Number(line.slice(3).trim());
      }
      if (!dataRaw) continue;
      let d = dataRaw;
      if (dataRaw[0] === '{' || dataRaw[0] === '[') {
        try {
          d = JSON.parse(dataRaw);
        } catch {}
      }
      events.push({ seq: id, event, data: d });
    }
  }
  return events;
}

async function section(title, fn) {
  log(`\n=== ${title} ===`);
  try {
    await fn();
  } catch (e) {
    fail++;
    log(`  ✗ 流程异常: ${e.message} (status=${e.status ?? '-'}, code=${e.code ?? '-'})`);
  }
}

(async () => {
  // 1. 认证（login.vue）
  await section('认证 AuthController', async () => {
    const r = await req('/api/auth/login', { method: 'POST', data: { account: 'demo' } });
    ok(r.token && r.userId && r.nickname !== undefined, 'login 返回 token/userId/nickname', JSON.stringify(r));
  });

  // 2. 字典（多页 onMounted）
  let scenarios, personas, frameworks;
  await section('字典 DictController', async () => {
    scenarios = await req('/api/scenarios');
    personas = await req('/api/personas');
    frameworks = await req('/api/frameworks');
    ok(Array.isArray(scenarios) && scenarios[0].guideQuestions, 'scenarios[].guideQuestions');
    ok(Array.isArray(personas) && Array.isArray(personas[0].focusDims), 'personas[].focusDims');
    ok(frameworks.some((f) => f.type === 'depth') && frameworks.some((f) => f.type === 'structure'), 'frameworks 有 depth/structure');
  });
  const scen = 'work_report';
  const fw = frameworks.find((f) => f.type === 'depth').code;

  // 3. 训练 5 步 - 固化分支 SCRIPT（L1 默认）
  await section('训练 5 步 · 固化分支(SCRIPT) · L1', async () => {
    const s = await req('/api/sessions', {
      method: 'POST',
      data: { mode: 'scenario', scenarioCode: scen, frameworkCode: fw, sessionMode: 'TRAIN' },
    });
    ok(s.step === 'DUMP', '建会话 step=DUMP', s.step);
    ok(s.scaffoldLevel, 'scaffoldLevel=' + s.scaffoldLevel);
    const s2 = await req(`/api/sessions/${s.id}/dump`, { method: 'POST', data: { rawDump: '项目延期了，团队士气低落，需要给老板一个交代和方案。' } });
    ok(s2.step === 'PROBING', 'dump 后 step=PROBING', s2.step);
    const br = await req(`/api/sessions/${s.id}/probe/branch`, { method: 'PUT', data: { branch: 'SCRIPT' } });
    ok(br.firstPrompt && br.totalSteps > 0, `选固化分支首题/总步数 (${br.totalSteps}步)`);
    // 逐步作答到 DONE
    let out,
      guard = 0;
    do {
      out = await req(`/api/sessions/${s.id}/probe/script/step`, {
        method: 'POST',
        data: { answer: '因为关键依赖方交付延迟，导致排期连锁后移；数据上线晚了12天，影响3个下游。我判断核心瓶颈是跨团队依赖没有提前锁定。' },
      });
    } while (out.action !== 'DONE' && ++guard < 12);
    ok(out.action === 'DONE', '固化脚本走完 action=DONE', out.action);
    ok(out.depthScore && typeof out.depthScore.tier === 'string', 'depthScore.tier 存在=' + out.depthScore?.tier);
    // ④ 结构化（L1 全扶：AI 直接给 outline）
    const ev = await stream(`/api/sessions/${s.id}/structure`, { idem: 'it-struct-1' });
    const st = ev.find((e) => e.event === 'structure');
    ok(st, '收到 structure 事件');
    ok(st && st.data.outline, 'L1 outline 非空（全扶给结构）');
    ok(ev.some((e) => e.event === 'done'), '收到 done 事件');
    // 幂等回放（同 key 重发）
    const ev2 = await stream(`/api/sessions/${s.id}/structure`, { idem: 'it-struct-1' });
    ok(ev2.some((e) => e.event === 'structure'), '幂等键重发仍可回放 structure');
    // ⑤ 反向训练
    const rev = await stream(`/api/sessions/${s.id}/reverse`, { idem: 'it-rev-1' });
    ok(rev.some((e) => e.event === 'token'), '反向训练有 token 流');
    // 归档
    const close = await req(`/api/sessions/${s.id}/archive`, { method: 'POST' });
    ok(close.session.status === 'closed', '归档 status=closed');
    ok(close.radar && typeof close.radar.independence === 'number', '归档返回 5 维 radar');
    ok(close.scaffoldAdjustment && close.scaffoldAdjustment.unlockHint, '归档返回调档+解锁提示');
  });

  // 4. AI 自由追问分支 + closeProbe
  await section('训练 ③ · AI 追问(SSE token/score/done) + 收束', async () => {
    const s = await req('/api/sessions', { method: 'POST', data: { mode: 'scenario', scenarioCode: scen, frameworkCode: fw } });
    await req(`/api/sessions/${s.id}/dump`, { method: 'POST', data: { rawDump: '我想清楚为什么这个产品增长停滞。' } });
    await req(`/api/sessions/${s.id}/probe/branch`, { method: 'PUT', data: { branch: 'AI' } });
    const ev = await stream(`/api/sessions/${s.id}/probe/ai`, {
      data: { answer: '因为新用户留存低，第7天只剩15%，核心功能没形成习惯回路。' },
      idem: 'it-ai-1',
    });
    ok(ev.some((e) => e.event === 'token'), 'AI 追问有 token（下一问）');
    const sc = ev.find((e) => e.event === 'score');
    ok(sc && typeof sc.data.total === 'number', 'AI 追问有 score(DepthScore.total)=' + sc?.data?.total);
    ok(ev.some((e) => e.event === 'done'), 'AI 追问有 done');
    // 用户「够了」→ closeProbe
    const closed = await req(`/api/sessions/${s.id}/probe/close`, { method: 'POST' });
    ok(closed.probePointClosed === true, 'closeProbe 后 probePointClosed=true');
    const st = await stream(`/api/sessions/${s.id}/structure`, { idem: 'it-ai-struct' });
    ok(st.some((e) => e.event === 'structure'), 'AI 分支收束后可结构化');
  });

  // 5. L3 放手：手动调档 → 用户提交产出（升档 gate）
  await section('档位手调 L3 → ④ 用户提交产出 + critique', async () => {
    const uid = 'itestL3';
    const set = await req('/api/me/scaffold', { method: 'PUT', data: { scenarioCode: scen, level: 'L3' }, userId: uid });
    ok(set.level === 'L3', '手动调档到 L3');
    const s = await req('/api/sessions', { method: 'POST', data: { mode: 'scenario', scenarioCode: scen, frameworkCode: fw }, userId: uid });
    ok(s.scaffoldLevel === 'L3', '新会话继承 L3 档位', s.scaffoldLevel);
    await req(`/api/sessions/${s.id}/dump`, { method: 'POST', data: { rawDump: '汇报项目进展。' }, userId: uid });
    await req(`/api/sessions/${s.id}/probe/branch`, { method: 'PUT', data: { branch: 'AI' }, userId: uid });
    await stream(`/api/sessions/${s.id}/probe/ai`, { data: { answer: '因为预算超支20%，根因是需求范围两次扩张未同步资源。' }, userId: uid, idem: 'L3-ai' });
    await req(`/api/sessions/${s.id}/probe/close`, { method: 'POST', userId: uid });
    const ev = await stream(`/api/sessions/${s.id}/structure`, { userId: uid, idem: 'L3-struct' });
    const st = ev.find((e) => e.event === 'structure');
    ok(st && st.data.outline === null, 'L3 放手 outline=null（不代劳）', JSON.stringify(st?.data?.outline));
    ok(st && /放手/.test(st.data.guidance || ''), 'L3 返回放手 guidance');
    const usr = await req(`/api/sessions/${s.id}/structure/user`, {
      method: 'POST',
      userId: uid,
      data: { content: '结论：项目可控但需追加预算。\n- 已完成里程碑3个，进度70%\n- 超支20%源于范围扩张\n- 建议追加15%预算并冻结范围' },
    });
    ok(usr.score && typeof usr.score.leadConclusionRatio === 'number', 'userStructure 返回 score');
    ok(Array.isArray(usr.critiques), 'userStructure 返回 critiques[]（L3 挑错）');
  });

  // 6. 角色视角：建会话→先猜→SSE揭晓
  await section('角色视角 RoleView · 先猜后揭晓(SSE reveal)', async () => {
    const p = personas[0].code;
    const s = await req('/api/sessions', { method: 'POST', data: { mode: 'role_view', personaCode: p, question: '一个项目延期了' } });
    ok(s.mode === 'role_view', '建 role_view 会话');
    await req(`/api/sessions/${s.id}/role-view/guess`, { method: 'POST', data: { guess: ['风险', '成本', '进度'] } });
    const ev = await stream(`/api/sessions/${s.id}/role-view/reveal`, { idem: 'rv-1' });
    const rv = ev.find((e) => e.event === 'reveal');
    ok(rv, '收到 reveal 事件');
    ok(rv && rv.data.reveal && Array.isArray(rv.data.reveal.hits), 'reveal.data.reveal.hits[]');
    ok(rv && rv.data.visionCounted === true, '先猜了 → visionCounted=true');
  });

  // 7. PPT：建会话→倒要点(dump)→SSE大纲→导出
  await section('PPT 输出 · 生成(SSE outline) + 导出 markdown', async () => {
    const s = await req('/api/sessions', { method: 'POST', data: { mode: 'ppt', scenarioCode: scen } });
    await req(`/api/sessions/${s.id}/dump`, { method: 'POST', data: { rawDump: '结论：Q3增长达标。论据：GMV+30%，新客+1.2万，留存提升5pct。' } });
    const ev = await stream(`/api/sessions/${s.id}/ppt/outline`, { idem: 'ppt-1' });
    const ol = ev.find((e) => e.event === 'outline');
    ok(ol, '收到 outline 事件');
    ok(ol && ol.data.id && Array.isArray(ol.data.slides), 'outline.data.id + slides[]');
    const got = await req(`/api/ppt/${ol.data.id}`);
    ok(got.id === ol.data.id, 'GET /api/ppt/{id} 回看一致');
    const md = await req(`/api/ppt/${ol.data.id}/export`, { method: 'GET', data: { format: 'markdown' } });
    ok(typeof md === 'string' && md.includes('##'), '导出 markdown 文本');
  });

  // 8. 成长系统：summary/history/transfer/quota/scaffold
  await section('成长系统 Growth', async () => {
    const g = await req('/api/me/growth');
    ok(typeof g.trainCount === 'number' && g.radar, 'growth summary + radar');
    const h = await req('/api/me/growth/history');
    ok(Array.isArray(h), 'growth/history[]');
    const t = await req('/api/me/transfer');
    ok(Array.isArray(t), 'transfer 历史[]');
    const q = await req('/api/me/quota');
    ok(q.probeDaily && typeof q.probeDaily.limit === 'number', 'quota.probeDaily.limit');
    const sc = await req('/api/me/scaffold', { method: 'GET', data: { scenarioCode: scen } });
    ok(sc.level && sc.label !== undefined, 'GET scaffold level/label');
  });

  // 9. 前后测
  await section('前后测 Assessment', async () => {
    const uid = 'itestBL-' + Date.now();
    const elig0 = await req('/api/assessment/retest/eligibility', { userId: uid });
    ok(elig0.eligible === false, '未基线 → 不可复测');
    const bl = await req('/api/assessment/baseline', {
      method: 'POST',
      userId: uid,
      data: { topic: '如何提升交付效率', artifact: '结论：交付效率瓶颈在评审环节。\n- 评审平均等待3天\n- 返工率25%\n- 建议引入预审清单，目标等待<1天' },
    });
    ok(bl.scaffoldAssigned && bl.note, 'baseline 返回起始档位+note，档=' + bl.scaffoldAssigned);
    const elig1 = await req('/api/assessment/retest/eligibility', { userId: uid });
    ok(typeof elig1.eligible === 'boolean' && elig1.needSessions !== undefined, '基线后资格查询含 needSessions');
  });

  // 10. 归档页：历史/详情/穿透/迁移
  await section('归档/历史 Archive · 列表+穿透分析(SSE)+迁移回填', async () => {
    const list = await req('/api/sessions/me');
    ok(Array.isArray(list) && list.length > 0, 'mySessions 列表非空 (' + list.length + ')');
    const target = list[0];
    const detail = await req(`/api/sessions/${target.id}`);
    ok(detail.id === target.id, 'getSession 详情');
    const ev = await stream(`/api/sessions/${target.id}/insight`, { idem: 'insight-1' });
    ok(ev.some((e) => e.event === 'token'), '穿透分析有 token 流');
    ok(ev.some((e) => e.event === 'done'), '穿透分析有 done');
    const tr = await req('/api/transfer', { method: 'POST', data: { sessionId: target.id, feedback: '真实汇报时老板一次通过，没被追问。' } });
    ok(tr.rewardPoints > 0, '迁移回填(仅感受)给积分=' + tr.rewardPoints);
  });

  // 11. 配额 429（前端 useStream 解析错误体）
  await section('配额 429 错误体（PPT 日配额耗尽）', async () => {
    const uid = 'itestQuota-' + Date.now();
    const q = await req('/api/me/quota', { userId: uid });
    const limit = q.pptDaily.limit;
    let got429 = false;
    for (let i = 0; i < limit + 2; i++) {
      const s = await req('/api/sessions', { method: 'POST', data: { mode: 'ppt', scenarioCode: scen }, userId: uid });
      try {
        await stream(`/api/sessions/${s.id}/ppt/outline`, { userId: uid });
      } catch (e) {
        if (e.status === 429) {
          got429 = true;
          ok(/配额/.test(e.message), '429 错误体含「配额」提示文案: ' + e.message);
          break;
        }
      }
    }
    ok(got429, `超过 ppt 日配额(${limit}) 触发 429`);
  });

  log(`\n========== 联调结果：${pass} 通过 / ${fail} 失败 ==========`);
  process.exit(fail ? 1 : 0);
})();
