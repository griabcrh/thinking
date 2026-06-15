// MindForge 后端全链路冒烟（M1 闭环验收脚本）
const BASE = 'http://localhost:8080';
const U = 'smoke-u1';
let pass = 0, fail = 0;

function ok(name, cond, extra = '') {
  if (cond) { pass++; console.log(`  ✔ ${name} ${extra}`); }
  else { fail++; console.log(`  ✘ ${name} ${extra}`); }
}

async function api(method, path, body, headers = {}) {
  const res = await fetch(BASE + path, {
    method,
    headers: { 'Content-Type': 'application/json', 'X-User-Id': U, ...headers },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch {}
  return { status: res.status, json, text };
}

// SSE：读完整流文本，解析 event 行
async function sse(path, body, headers = {}) {
  const res = await fetch(BASE + path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'X-User-Id': U, ...headers },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  const events = [...text.matchAll(/^event:(.+)$/gm)].map(m => m[1].trim());
  return { status: res.status, text, events };
}

console.log('== 1. 登录 / Holdout 分组 ==');
{
  const r = await api('POST', '/api/auth/login', { account: 'smoke' });
  ok('web 登录', r.json?.code === 0 && r.json.data.token, `group=${r.json?.data?.experimentGroup}`);
}

console.log('== 2. 基线测（定初始档） ==');
{
  const artifact = '项目延期风险已经可控，需要追加一名开发\n- 进度完成 80%，里程碑 3/4 达成\n- 因为依赖方延期导致联调推迟 5 天\n- 假设市场窗口不变的前提下，2 月上线仍可行';
  const r = await api('POST', '/api/assessment/baseline', { topic: '工作汇报', artifact });
  ok('基线测评分+定档', r.json?.code === 0 && r.json.data.scaffoldAssigned,
    `档位=${r.json?.data?.scaffoldAssigned} 深度=${r.json?.data?.assessment?.depth?.total} 结构=${r.json?.data?.assessment?.structure?.leadConclusionRatio}`);
  const r2 = await api('POST', '/api/assessment/baseline', { topic: 'x', artifact: 'y' });
  ok('基线不可重做(防刷)', r2.status === 400);
}

console.log('== 3. 场景训练 5 步（分支 A 固化 → SCRIPT_THEN_AI 组合） ==');
let sid;
{
  let r = await api('POST', '/api/sessions', { scenarioCode: 'work_report', frameworkCode: 'first_principle' });
  sid = r.json?.data?.id;
  ok('① 建会话', !!sid, `step=${r.json?.data?.step} 档位=${r.json?.data?.scaffoldLevel}`);

  r = await api('POST', `/api/sessions/${sid}/dump`, { rawDump: '项目延期了，老板要我汇报。我觉得是依赖方的问题，但也可能是我们排期太乐观。' });
  ok('② 倒想法→PROBING', r.json?.data?.step === 'PROBING');

  // 非法跳步守卫
  r = await sse(`/api/sessions/${sid}/reverse`);
  ok('守卫:②后不可直达⑤', r.status === 409 || r.text.includes('STEP') || r.text.includes('40900'));

  r = await api('PUT', `/api/sessions/${sid}/probe/branch`, { branch: 'SCRIPT' });
  ok('③ 选固化分支', r.json?.code === 0 && r.json.data.firstPrompt, `共${r.json?.data?.totalSteps}步`);

  // 4 步作答（带各维信号词保证达标）
  const answers = [
    '我要解决的问题是：帮老板在明天的会上，搞清楚项目延期的真实原因和补救方案。',
    '默认的前提至少有两条：1.假设依赖方的排期不可谈判；2.假设上线日期不能动，这两个前提未必成立。',
    '依赖方排期：惯例，因为合同里没写死，是大家默认的假设\n上线日期：事实，合同承诺，不可动摇',
    '如果推翻「依赖方排期不可谈判」这个惯例，新解法是：用我们的测试资源换他们提前一周交付，因为这通过资源互换机制改变了双方的激励。',
  ];
  let done = false;
  for (const a of answers) {
    r = await api('POST', `/api/sessions/${sid}/probe/script/step`, { answer: a });
    if (r.json?.data?.action === 'DONE') done = true;
  }
  ok('③ 固化 4 步走完', done);

  // 不达标→重问→降级（新会话单测一步）
  r = await api('PUT', `/api/sessions/${sid}/probe/branch`, { branch: 'SCRIPT_THEN_AI' });
  ok('③ 固化→AI 补盲点(不重置)', r.json?.code === 0 && r.json.data.branch === 'SCRIPT_THEN_AI');

  const s1 = await sse(`/api/sessions/${sid}/probe/ai`, { answer: '因为资源互换改变了激励，所以依赖方有动力提前。我修正一下之前的判断：根因不是依赖方，是我们的合同机制。' }, { 'X-Idempotency-Key': 'idem-ai-1' });
  ok('③ AI 追问流式(token+score+done)', s1.events.includes('token') && s1.events.includes('score') && s1.events.includes('done'));

  // 幂等重放：同 key 不重调 LLM，回放同样事件
  const s2 = await sse(`/api/sessions/${sid}/probe/ai`, { answer: '随便发' }, { 'X-Idempotency-Key': 'idem-ai-1' });
  ok('幂等键重放(§18.2)', s2.events.includes('done') && s2.text.length > 0);

  const st = await sse(`/api/sessions/${sid}/structure`);
  ok('④ 结构化生成', st.events.includes('structure') && st.events.includes('done'));

  r = await api('POST', `/api/sessions/${sid}/structure/user`, { content: '结论：项目可以按期上线，需要用测试资源交换依赖方提前交付\n- 进度完成 80%，里程碑 3/4\n- 依赖方延期 5 天是当前唯一阻塞\n- 资源互换方案已与对方初步沟通' });
  ok('④ 用户产出评分(打分源B)', r.json?.code === 0, `结论先行度=${r.json?.data?.score?.leadConclusionRatio} 点评=${r.json?.data?.comment?.slice(0, 18)}`);

  const rv = await sse(`/api/sessions/${sid}/reverse`);
  ok('⑤ 反向训练流式', rv.events.includes('token') && rv.events.includes('done'));

  r = await api('POST', `/api/sessions/${sid}/archive`);
  const radar = r.json?.data?.radar;
  ok('归档→5维雷达+调档', r.json?.code === 0 && radar && radar.penetration > 0,
    `穿透=${radar?.penetration} 独立=${radar?.independence} 结论先行(user)=${radar?.leadConclusionUser} 提示=${r.json?.data?.scaffoldAdjustment?.unlockHint ?? ''}`);
}

console.log('== 4. 成长系统 ==');
{
  const r = await api('GET', '/api/me/growth');
  ok('雷达汇总', r.json?.code === 0 && r.json.data.trainCount >= 1,
    `训练${r.json?.data?.trainCount}次 平均${r.json?.data?.avgScore}`);
}

console.log('== 5. 角色视角先猜后揭晓 ==');
{
  let r = await api('POST', '/api/sessions', { mode: 'role_view', personaCode: 'pm', question: '一个项目延期了' });
  const rid = r.json?.data?.id;
  ok('建 role_view 会话', !!rid);
  r = await api('POST', `/api/sessions/${rid}/role-view/guess`, { guess: ['进度', '资源', '老板满意度'] });
  ok('先猜', r.json?.code === 0);
  const rv = await sse(`/api/sessions/${rid}/role-view/reveal`);
  ok('揭晓+命中对比', rv.events.includes('reveal') && rv.text.includes('hitRatio'));
}

console.log('== 6. PPT 大纲 + 导出 ==');
{
  let r = await api('POST', '/api/sessions', { mode: 'ppt', scenarioCode: 'work_report' });
  const pid = r.json?.data?.id;
  const st = await sse(`/api/sessions/${pid}/ppt/outline`);
  ok('生成大纲(SSE)', st.events.includes('outline'));
  const m = st.text.match(/"outlineId":"(p\d+)"/);
  if (m) {
    r = await api('GET', `/api/ppt/${m[1]}/export?format=markdown`);
    ok('导出 Markdown', r.json?.code === 0 && r.json.data.includes('##'));
  } else { ok('导出 Markdown', false, '未拿到 outlineId'); }
}

console.log('== 7. 救火模式 → 微训练（§12） ==');
{
  let r = await api('POST', '/api/sessions', { scenarioCode: 'work_report', sessionMode: 'FIRESCUE' });
  const fid = r.json?.data?.id;
  r = await api('POST', `/api/sessions/${fid}/dump`, { rawDump: '明天就要汇报，先帮我出结构。' });
  ok('救火停在 DUMP', r.json?.data?.step === 'DUMP');
  const st = await sse(`/api/sessions/${fid}/structure`);
  ok('救火跳③直达④', st.events.includes('structure'));
  r = await api('GET', `/api/sessions/${fid}/firescue/micro`);
  ok('微训练 3 问', r.json?.code === 0 && r.json.data.length >= 1, `q1=${r.json?.data?.[0]?.slice(0, 20)}`);
  r = await api('POST', `/api/sessions/${fid}/firescue/micro`, { answer: '因为进展符合预期是老板最关心的判断，把它当结论是结论先行；它的依据是里程碑数据。' });
  ok('微训练答对计次', r.json?.code === 0 && r.json.data.passed === true);
  r = await api('POST', `/api/sessions/${fid}/archive`);
  ok('救火归档(不计北极星)', r.json?.code === 0);
}

console.log('== 8. 穿透分析 + 配额 ==');
{
  let r = await api('POST', '/api/sessions', { mode: 'insight', topic: '项目延期' });
  const iid = r.json?.data?.id;
  const st = await sse(`/api/sessions/${iid}/insight`);
  ok('穿透分析流式', st.events.includes('token'));
  // 配额耗尽（insight 每日 3 次）
  await sse(`/api/sessions/${iid}/insight`);
  await sse(`/api/sessions/${iid}/insight`);
  const st4 = await sse(`/api/sessions/${iid}/insight`);
  ok('配额 429(§15.1)', st4.status === 429 || st4.text.includes('42900') || st4.text.includes('配额'));
  r = await api('GET', '/api/me/quota');
  ok('配额快照', r.json?.code === 0, `insight=${JSON.stringify(r.json?.data?.insightDaily)}`);
}

console.log('== 9. 复测资格 / 迁移分 ==');
{
  let r = await api('GET', '/api/assessment/retest/eligibility');
  ok('复测资格查询', r.json?.code === 0, `eligible=${r.json?.data?.eligible} sessions=${r.json?.data?.trainSessions}`);
  r = await api('POST', '/api/transfer', { sessionId: sid, feedback: '真实汇报用上了结论先行，老板没打断我', artifact: '结论：Q3 营收增长 12%，超出预期\n- 数据来自财务 6 月报表\n- 因为新渠道贡献了 8 个点' });
  ok('迁移回填+迁移分', r.json?.code === 0 && r.json.data.rewardPoints === 50, `迁移分=${r.json?.data?.transferScore}`);
}

console.log('== 10. 运营统计（北极星剔除救火） ==');
{
  const r = await api('GET', '/api/admin/stats');
  const d = r.json?.data;
  ok('统计聚合', r.json?.code === 0 && d.northStarTrainSessions >= 1,
    `北极星=${d?.northStarTrainSessions} 救火=${d?.firescueSessions} 微训练转化=${d?.microConvertRate}`);
  console.log('   漏斗:', JSON.stringify(d?.funnel));
}

console.log('== 11. /ws/stream（小程序统一流式通道） ==');
{
  // 新建一个 AI 分支会话，走 WS 真实追问流
  let r = await api('POST', '/api/sessions', { scenarioCode: 'defense', frameworkCode: 'root_arrow' });
  const wid = r.json?.data?.id;
  await api('POST', `/api/sessions/${wid}/dump`, { rawDump: '方案被质疑成本太高，我需要答辩。' });
  await api('PUT', `/api/sessions/${wid}/probe/branch`, { branch: 'AI' });

  // node22 内置 WebSocket
  const result = await new Promise((resolve) => {
    const ws = new WebSocket('ws://localhost:8080/ws/stream');
    const evts = [];
    const timer = setTimeout(() => { ws.close(); resolve(evts); }, 8000);
    ws.onopen = () => ws.send(JSON.stringify({ reqId: 'r1', type: 'PROBE_AI', sessionId: wid, payload: { answer: '因为成本高是由人力结构导致的，机制上可以通过外包降低。' }, idempotencyKey: 'idem-ws-1' }));
    ws.onmessage = (m) => {
      const j = JSON.parse(m.data);
      evts.push(j.event);
      if (j.event === 'done' || j.event === 'error') { clearTimeout(timer); ws.close(); resolve(evts); }
    };
    ws.onerror = () => { clearTimeout(timer); resolve(evts); };
  });
  ok('WS 真实追问流(token+score+done)', result.includes('token') && result.includes('score') && result.includes('done'), `events=${result.join(',')}`);
}

console.log(`\n==== 冒烟结果: ${pass} 通过, ${fail} 失败 ====`);
process.exit(fail === 0 ? 0 : 1);
