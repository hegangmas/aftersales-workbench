<template>
  <section class="sop-workspace" aria-label="知识库">
    <header class="card sop-topbar">
      <div class="topbar-left">
        <nav class="sop-breadcrumb" aria-label="当前位置">
          <strong class="crumb-current">知识库 SOP</strong>
          <span class="crumb-sep" aria-hidden="true">/</span>
          <span>{{ activeGroup ? activeGroup.category : '全部故障' }}</span>
        </nav>
        <span class="badge badge--lock">只读发布版</span>
      </div>
      <button class="btn secondary btn-sm" type="button" @click="downloadTemplate">模板下载</button>
    </header>
    <section class="panel">
      <h3>版本与维护</h3>
      <p>生效版本 {{ displayedEntry && displayedEntry.version ? displayedEntry.version : '—' }}</p>
      <p class="muted">这里只展示已发布步骤。编辑、评审和发布在「SOP 与规则」。</p>
    </section>

    <div
      v-if="statusNotice.text"
      class="status-banner"
      :class="statusNotice.tone"
      role="status"
      aria-live="polite"
    >
      <span>{{ statusNotice.text }}</span>
      <button
        type="button"
        class="banner-close"
        aria-label="关闭提示"
        @click="statusNotice.text = ''"
      >
        ×
      </button>
    </div>

    <div class="sop-columns">
      <SopCategoryTree
        :read-only="true"
        :loading="loading"
        :category-groups="categoryGroups"
        :active-category-name="activeCategoryName"
        @select="selectCategory"
      />

      <SopStepsPanel
        :read-only="true"
        :busy="false"
        :active-group="activeGroup"
        :displayed-entry="displayedEntry"
        :is-viewing-non-default-version="false"
        :is-editing-sop="false"
        :sop-draft="readonlySopDraft"
        :evidence-options="[]"
        :status-badge-class="noopStatusBadge"
        :status-label="noopStatusLabel"
      />

      <SopRulesSidebar
        :read-only="true"
        :busy="false"
        :active-group="activeGroup"
        :displayed-entry="displayedEntry"
        :is-editing-rules="false"
        :has-pending-rule-changes="false"
        :rule-draft="readonlyRuleDraft"
        :status-badge-class="noopStatusBadge"
        :status-label="noopStatusLabel"
      />
    </div>
  </section>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { listKnowledgeSops } from '../../api/workbench'
import { SOP_CATEGORIES } from '../../status'
import SopCategoryTree from '../../components/sop/SopCategoryTree.vue'
import SopRulesSidebar from '../../components/sop/SopRulesSidebar.vue'
import SopStepsPanel from '../../components/sop/SopStepsPanel.vue'

const CATEGORY_ORDER = SOP_CATEGORIES

const FALLBACK_KNOWLEDGE_SOPS = [
  {
    id: 'fallback-1',
    category: '无法充电·桩体',
    title: '无法充电·桩体 · SOP步骤',
    version: 'V3.0',
    evidenceMode: '时序+可视混合类',
    customerSteps: ['确认车辆已熄火、枪头插到位并听到锁止声', '查看桩体指示灯颜色与屏幕报错代码', '引导客户断电1分钟后重新上电复测'],
    onsiteSteps: ['核对平台报文与故障时点充电记录', '现场测量输出电压/PE接地并与同站对照', '单变量替换（枪头/模块）并留复测依据'],
    requiredEvidence: ['photo', 'platform_data'],
    gradeHint: 'A级需平台报文/日志佐证；B级需现场采集与对照；C级禁止换装',
    updatedAt: '2026-11-29 10:00'
  },
  {
    id: 'fallback-2',
    category: '充电中断·枪头',
    title: '充电中断·枪头/桩体 · SOP步骤',
    version: 'V3.0',
    evidenceMode: '时序类（故障时点+充电记录）',
    customerSteps: ['记录中断精确时间（到分钟）及车端提示', '检查枪头与插座是否松动或过热并重新插拔', '条件允许时换枪或换车对照测试'],
    onsiteSteps: ['调取平台会话停止原因与电流曲线', '现场检测枪温、接触器与接地电阻', '单变量替换测试并留痕'],
    requiredEvidence: ['timestamp_log', 'platform_data', 'swap_test'],
    gradeHint: 'A级需平台停止原因+日志；B级需同站对照或替换测试；C级禁止换装',
    updatedAt: '2026-11-29 10:00'
  },
  {
    id: 'fallback-3',
    category: '离线失联·通信模块',
    title: '离线失联·通信模块 · SOP步骤',
    version: 'V3.0',
    evidenceMode: '时序/通信类（照片无效）',
    customerSteps: ['确认桩体电源正常与网络指示灯状态', '记录断网大致时间并观察周边4G信号', '引导断电1分钟后上电观察重连'],
    onsiteSteps: ['核查SIM卡槽接触与天线连接', '核对SIM到期时间与程序版本', '采集本地通信日志并与同站其他桩对照'],
    requiredEvidence: ['timestamp_log', 'site_compare', 'platform_data'],
    gradeHint: 'A级需通信日志/SIM状态佐证；B级需现场信号与卡槽核查；C级禁止换装',
    updatedAt: '2026-11-29 10:00'
  },
  {
    id: 'fallback-4',
    category: '黑屏显示异常·屏幕',
    title: '黑屏显示异常·屏幕 · SOP步骤',
    version: 'V3.0',
    evidenceMode: '可视类（屏幕画面照片/短视频）',
    customerSteps: ['拍摄屏幕黑屏或花屏的清晰照片', '确认现场供电正常且无跳闸', '断电1分钟后重启观察屏幕是否恢复'],
    onsiteSteps: ['现场核验屏幕排线与供电电压', '读取桩体日志确认是否系统卡死', '更换显示模块后复测启动画面'],
    requiredEvidence: ['photo', 'video'],
    gradeHint: 'A级需日志佐证系统故障；B级需现场供电核验；C级禁止换装',
    updatedAt: '2026-11-29 10:00'
  },
  {
    id: 'fallback-5',
    category: '枪锁卡滞·枪头',
    title: '枪锁卡滞·枪头 · SOP步骤',
    version: 'V3.0',
    evidenceMode: '可视+操作类（录屏优先）',
    customerSteps: ['录下插枪-锁止-拔枪全过程短视频', '检查锁止插针是否弯曲或有异物', '换用同站另一把枪对照验证'],
    onsiteSteps: ['现场拆检枪锁机构并留存照片', '测量锁止电磁铁动作电流', '更换枪头后完整插拔复测'],
    requiredEvidence: ['video', 'photo'],
    gradeHint: 'A级需拆检证据；B级需对照验证记录；C级禁止换装',
    updatedAt: '2026-11-29 10:00'
  },
  {
    id: 'fallback-6',
    category: '烧蚀破损·外观件',
    title: '烧蚀破损·外观件 · SOP步骤',
    version: 'V3.0',
    evidenceMode: '可视类（清晰照片或短视频）',
    customerSteps: ['确认现场无漏电冒烟等安全风险', '拍摄受损部位全景与细节清晰照片', '停止使用该枪并等待工程师上门'],
    onsiteSteps: ['核验实物损伤程度与绝缘状态', '测量绝缘与接触电阻并留数据', '更换外观件/线束后完整复测'],
    requiredEvidence: ['photo', 'video'],
    gradeHint: 'A级需照片+绝缘数据；B级需现场核验；安全类缺陷即时停用',
    updatedAt: '2026-11-29 10:00'
  },
  {
    id: 'fallback-7',
    category: '计量计费异常·计量/平台',
    title: '计量计费异常·计量/平台 · SOP步骤',
    version: 'V3.0',
    evidenceMode: '平台账单+电量对照',
    customerSteps: ['核对充电订单号、起止时间与账单金额', '确认车端表显充电量与结算电量差异', '留存异常订单截图或订单编号'],
    onsiteSteps: ['核查电表计量模块脉冲与CT接线', '对比平台原始报文电量与本地电表读数', '确认计量误差是否超出国标范围'],
    requiredEvidence: ['platform_data', 'timestamp_log'],
    gradeHint: 'A级需电表与平台报文差异佐证；B级需现场校准记录；C级仅客户主观异议',
    updatedAt: '2026-11-29 10:00'
  },
  {
    id: 'fallback-8',
    category: '空开跳闸·配电箱',
    title: '空开跳闸·配电箱 · SOP步骤',
    version: 'V3.0',
    evidenceMode: '可视+电气测量类',
    customerSteps: ['拍摄配电箱空开状态与铭牌照片', '确认跳闸时机（插枪即跳/充电中跳）', '合闸一次观察是否复跳并记录'],
    onsiteSteps: ['现场测量漏保动作值与线路绝缘', '核验线径、空开规格与接地阻值', '区分桩端漏电与配电侧容量问题'],
    requiredEvidence: ['photo', 'timestamp_log'],
    gradeHint: 'A级需漏电实测；B级需配电侧核验；涉及施工责任走安装整改',
    updatedAt: '2026-11-29 10:00'
  },
  {
    id: 'fallback-9',
    category: '安装接线缺陷·施工工艺',
    title: '安装接线缺陷·施工工艺 · SOP步骤',
    version: 'V3.0',
    evidenceMode: '可视类（现场照片为主）',
    customerSteps: ['确认现场无漏电冒烟等安全风险', '请客户拍摄安装位置、配电箱与铭牌照片', '核对原始安装验收单与施工服务商'],
    onsiteSteps: ['现场核验线径、空开规格与接地阻值', '留存整改前后对比照片', '关联原安装服务商责任归属'],
    requiredEvidence: ['photo', 'video'],
    gradeHint: '安装施工问题优先走安装整改，非设备本身故障禁止换装',
    updatedAt: '2026-11-29 10:00'
  }
]

const readonlySopDraft = {
  title: '',
  version: '',
  evidenceMode: '',
  gradeHint: '',
  customerSteps: [],
  onsiteSteps: [],
  requiredEvidence: []
}
const readonlyRuleDraft = {}

const loading = ref(false)
const categoryGroups = ref([])
const activeCategoryName = ref('')
const statusNotice = reactive({ text: '', tone: 'info' })

function downloadTemplate() {
  const entry = displayedEntry.value || {}
  const lines = [entry.category || 'SOP', '版本 ' + (entry.version || '')]
    .concat((entry.customerSteps || []).map((step, index) => '客户 ' + (index + 1) + '. ' + step))
    .concat((entry.onsiteSteps || []).map((step, index) => '现场 ' + (index + 1) + '. ' + step))
  const blob = new Blob([lines.join('\n')], { type: 'text/plain;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = 'sop-template.txt'
  link.click()
  URL.revokeObjectURL(url)
}

function noopStatusBadge() {
  return ''
}

function noopStatusLabel() {
  return ''
}

function normalizeSteps(raw) {
  if (!Array.isArray(raw)) return []
  return raw
    .map(item => (typeof item === 'string' ? item : item && item.text ? String(item.text) : ''))
    .map(text => text.trim())
    .filter(Boolean)
}

function normalizeEvidence(raw) {
  if (!Array.isArray(raw)) return []
  return raw.map(item => String(item || '').trim()).filter(Boolean)
}

function toReadOnlyEntry(row) {
  return {
    id: row.id,
    category: String(row.category || '').trim() || '未分类',
    title: String(row.title || '').trim() || String(row.category || ''),
    version: String(row.version || 'V1.0'),
    evidenceMode: String(row.evidenceMode || ''),
    customerSteps: normalizeSteps(row.customerSteps).slice(0, 3),
    onsiteSteps: normalizeSteps(row.onsiteSteps),
    requiredEvidence: normalizeEvidence(row.requiredEvidence),
    gradeHint: String(row.gradeHint || ''),
    updatedAt: row.updatedAt || ''
  }
}

function groupByCategory(entries) {
  const map = new Map()
  entries.forEach(raw => {
    const entry = toReadOnlyEntry(raw)
    if (!map.has(entry.category)) {
      map.set(entry.category, [])
    }
    map.get(entry.category).push(entry)
  })

  const groups = Array.from(map.entries()).map(([category, versions]) => ({
    category,
    versions,
    publishedEntry: versions[0] || null,
    latestDraft: null,
    defaultEntry: versions[0]
  }))

  groups.sort((a, b) => {
    const idxA = CATEGORY_ORDER.indexOf(a.category)
    const idxB = CATEGORY_ORDER.indexOf(b.category)
    if (idxA !== -1 && idxB !== -1) return idxA - idxB
    if (idxA !== -1) return -1
    if (idxB !== -1) return 1
    return a.category.localeCompare(b.category, 'zh-Hans-CN')
  })

  return groups
}

const activeGroup = computed(() => {
  if (!categoryGroups.value.length) return null
  return categoryGroups.value.find(g => g.category === activeCategoryName.value) || categoryGroups.value[0]
})

const displayedEntry = computed(() => {
  return activeGroup.value ? activeGroup.value.defaultEntry : null
})

function selectCategory(category) {
  activeCategoryName.value = category
}

async function loadSops() {
  loading.value = true
  statusNotice.text = ''
  try {
    const rows = await listKnowledgeSops()
    const list = Array.isArray(rows) && rows.length ? rows : FALLBACK_KNOWLEDGE_SOPS
    if (!Array.isArray(rows) || !rows.length) {
      statusNotice.text = '后端暂无已发布 SOP，当前展示内置只读样例'
      statusNotice.tone = 'warn'
    }
    categoryGroups.value = groupByCategory(list)
    activeCategoryName.value = categoryGroups.value[0] ? categoryGroups.value[0].category : ''
  } catch (ignore) {
    categoryGroups.value = groupByCategory(FALLBACK_KNOWLEDGE_SOPS)
    activeCategoryName.value = categoryGroups.value[0] ? categoryGroups.value[0].category : ''
    statusNotice.text = '知识库接口暂不可用，已自动切换为内置只读样例'
    statusNotice.tone = 'warn'
  } finally {
    loading.value = false
  }
}

onMounted(loadSops)
</script>

<style scoped>
.sop-workspace {
  display: grid;
  gap: var(--gutter);
  color: var(--text-primary);
  font-size: var(--fs-body-sm);
  line-height: var(--lh-body-sm);
}

.badge--lock::before {
  content: "";
  width: 12px;
  height: 12px;
  flex: none;
  background: currentColor;
  -webkit-mask: var(--icon-lock) center / contain no-repeat;
  mask: var(--icon-lock) center / contain no-repeat;
}

.sop-topbar {
  display: flex;
  flex-direction: row;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--space-3);
  min-height: 48px;
  padding: var(--space-2) var(--card-px);
}

.topbar-left {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  min-width: 0;
}

.sop-breadcrumb {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: var(--fs-body-sm);
  color: var(--text-tertiary);
}

.crumb-sep {
  color: var(--text-disabled);
}

.crumb-current {
  color: var(--text-primary);
  font-size: var(--fs-body);
  font-weight: var(--fw-semibold);
}

.status-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-3);
  padding: 10px 14px;
  border-radius: var(--radius-md);
  font-size: var(--fs-body-sm);
}

.status-banner.info {
  background: var(--brand-50);
  border: 1px solid var(--brand-100);
  color: var(--brand-700);
}

.status-banner.warn {
  background: var(--warning-bg);
  border: 1px solid var(--warning-border);
  color: var(--warning-fg);
}

.status-banner.danger {
  background: var(--danger-bg);
  border: 1px solid var(--danger-border);
  color: var(--danger-fg);
}

.banner-close {
  border: 0;
  background: transparent;
  color: inherit;
  font-size: 16px;
  line-height: 1;
  padding: 2px 6px;
  cursor: pointer;
}

.sop-columns {
  display: grid;
  grid-template-columns: minmax(220px, 252px) minmax(0, 1.45fr) minmax(300px, 356px);
  gap: var(--gutter);
  align-items: start;
}

@media (max-width: 1120px) {
  .sop-columns {
    grid-template-columns: minmax(220px, 252px) minmax(0, 1fr);
  }
}

@media (max-width: 780px) {
  .sop-columns {
    grid-template-columns: 1fr;
  }
}
</style>
