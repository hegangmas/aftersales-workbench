<template>
  <section class="panel evi-fold-card">
    <div class="evi-fold-head" @click="expanded = !expanded">
      <div class="evi-head-left">
        <h3>证据与录音</h3>
        <span class="mini-tag" :class="missingRequired.length ? 'warn' : 'ok'">
          已收 {{ collectedRequiredCount }} / 必传 {{ requiredCodes.length }}
          <template v-if="missingRequired.length"> · 缺「{{ missingRequired.map(evidenceTypeLabel).join('、') }}」</template>
          <template v-else-if="requiredCodes.length"> · 必传已齐</template>
        </span>
      </div>
      <div class="evi-head-right" @click.stop>
        <button v-if="canProcess" type="button" class="btn soft btn-xs" @click="modalOpen = true">＋ 补传证据</button>
        <button type="button" class="btn secondary btn-xs" @click="expanded = !expanded">
          {{ expanded ? '收起' : '展开详情' }}
        </button>
      </div>
    </div>

    <!-- C2：固定三格摘要（平台报文 / 现场照片 / 录屏） -->
    <div class="evi-grid">
      <div v-for="slot in slots" :key="slot.key" class="evi-slot" :class="{ filled: slot.count > 0 }" @click="modalOpen = true">
        <div class="e-name">
          <span>{{ slot.title }}</span>
          <span v-if="slot.required && slot.count > 0" class="mini-tag ok">已齐</span>
          <span v-else-if="slot.required" class="mini-tag danger">必传</span>
          <span v-else class="mini-tag neutral">可选</span>
        </div>
        <div class="e-meta">{{ slot.latestFile }}</div>
        <div class="e-hint">{{ slot.hint }}</div>
      </div>
    </div>

    <!-- 展开后的证据与 C4 折叠通话录音 -->
    <div v-if="expanded" class="evi-expanded-body">
      <div v-if="evidences.length" class="evi-list-compact">
        <div v-for="(item, idx) in evidences" :key="item.id || idx" class="evi-list-row">
          <span class="mini-tag info">{{ evidenceTypeLabel(item.evidenceType) || item.evidenceType }}</span>
          <span class="evi-file">{{ item.fileName || item.note }}</span>
          <span class="muted">{{ sourceLabel(item.source) }} · {{ item.actor }} · {{ dateLabel(item.createdAt) }}</span>
          <span v-if="isCustomerSource(item.source) && isEngineer" class="muted">（客户原件不可删）</span>
        </div>
      </div>
      <p v-else class="muted" style="margin:8px 0;">暂未登记真实证据，可点击右上「＋ 补传证据」。</p>

      <!-- C4：通话录音折叠在证据区底部，一行一条，点击侧滑播放 -->
      <details class="rec-fold">
        <summary class="rec-fold-sum">
          <span>通话录音（{{ callRecordings.length }} 条）</span>
          <span class="muted">点击展开与播放 ›</span>
        </summary>
        <div class="rec-fold-list">
          <div v-for="rec in callRecordings" :key="rec.id" class="rec-row">
            <button
              type="button"
              class="play-btn"
              :aria-label="'播放 ' + rec.id"
              @click="activeRec = rec"
            >▶</button>
            <span class="mono">{{ rec.time }}</span>
            <span>{{ rec.title }}</span>
            <span class="muted mono">{{ rec.duration }}</span>
            <span class="muted">{{ rec.caller || '400 来电' }}</span>
          </div>
        </div>
      </details>
    </div>

    <!-- 全部证据 & 补传弹窗 -->
    <div v-if="modalOpen" class="modal-backdrop" @click.self="modalOpen = false">
      <div class="modal-card" role="dialog" aria-label="全部证据与补传">
        <div class="fig2-card-head">
          <h3>证据明细与补传</h3>
          <button type="button" class="icon-close" aria-label="关闭" @click="modalOpen = false">×</button>
        </div>
        <SopEvidencePanel
          :problem="problem"
          :busy="busy"
          :can-process="canProcess"
          @add-evidence="onAddEvidence"
          @assess="$emit('assess', $event)"
        />
      </div>
    </div>

    <!-- C4：录音侧滑播放抽屉 -->
    <div v-if="activeRec" class="modal-backdrop" @click.self="activeRec = null">
      <div class="drawer-card" role="dialog" aria-label="录音播放">
        <div class="fig2-card-head">
          <h3>录音播放 · {{ activeRec.id }}</h3>
          <button type="button" class="icon-close" aria-label="关闭" @click="activeRec = null">×</button>
        </div>
        <div class="inset" style="margin-top:8px;">
          <div><strong>{{ activeRec.title }}</strong></div>
          <div class="muted" style="margin-top:4px;">时间：{{ activeRec.time }} · 时长：{{ activeRec.duration }}</div>
          <div class="muted" style="margin-top:4px;">来源号码：{{ activeRec.caller || '400 客服热敏记录' }}</div>
        </div>
        <p class="stage-note" style="margin-top:12px;">正在模拟播放通话录音（400 录音服务接入后将输出真实音频流）。</p>
        <div style="margin-top:12px;display:flex;gap:8px;">
          <button type="button" class="btn secondary btn-sm" @click="activeRec = null">停止并关闭</button>
        </div>
      </div>
    </div>
  </section>
</template>

<script setup>
import { computed, ref } from 'vue'
import SopEvidencePanel from '../SopEvidencePanel.vue'
import { dateLabel, evidenceTypeLabel } from '../../status'

const props = defineProps({
  problem: { type: Object, required: true },
  callRecordings: { type: Array, default: () => [] },
  busy: Boolean,
  canProcess: Boolean,
  isEngineer: Boolean
})

const emit = defineEmits(['add-evidence', 'assess'])

const expanded = ref(false)
const modalOpen = ref(false)
const activeRec = ref(null)

const evidences = computed(() => props.problem?.evidences || [])
const requiredCodes = computed(() => props.problem?.sop?.requiredEvidence || [])

const missingRequired = computed(() => {
  const existingTypes = new Set(evidences.value.map(e => e.evidenceType))
  return requiredCodes.value.filter(code => !existingTypes.has(code))
})

const collectedRequiredCount = computed(() => requiredCodes.value.length - missingRequired.value.length)

const slots = computed(() => {
  const byTypes = types => evidences.value.filter(e => types.includes(e.evidenceType))
  const platformItems = byTypes(['platform_data', 'timestamp_log', 'site_compare', 'swap_test'])
  const photoItems = byTypes(['photo'])
  const videoItems = byTypes(['video'])

  const isReq = types => requiredCodes.value.some(c => types.includes(c))
  const sopHint = (types, fallback) => {
    const idx = (props.problem?.sop?.requiredEvidence || []).findIndex(c => types.includes(c))
    return idx >= 0 ? `必传 · 来自 SOP 要求第 ${idx + 1} 项` : fallback
  }

  return [
    {
      key: 'platform',
      title: '平台报文/时序',
      count: platformItems.length,
      required: isReq(['platform_data', 'timestamp_log', 'site_compare', 'swap_test']),
      latestFile: platformItems[0]?.fileName || platformItems[0]?.note || '尚未采集',
      hint: sopHint(['platform_data', 'timestamp_log', 'site_compare', 'swap_test'], '充电记录与平台日志')
    },
    {
      key: 'photo',
      title: '现场照片',
      count: photoItems.length,
      required: isReq(['photo']),
      latestFile: photoItems[0]?.fileName || photoItems[0]?.note || '尚未上传',
      hint: sopHint(['photo'], '桩体铭牌与告警状态')
    },
    {
      key: 'video',
      title: '录屏/短视频',
      count: videoItems.length,
      required: isReq(['video']),
      latestFile: videoItems[0]?.fileName || videoItems[0]?.note || '尚未上传',
      hint: sopHint(['video'], '插枪异常过程短视频')
    }
  ]
})

function sourceLabel(source) {
  return {
    agent: '坐席/手动录入',
    sms: '短信回传(客户)',
    miniprogram: '小程序(客户)',
    field: '现场采集'
  }[source] || source || '手动录入'
}

function isCustomerSource(source) {
  return source === 'sms' || source === 'miniprogram'
}

function onAddEvidence(form) {
  emit('add-evidence', form)
  modalOpen.value = false
}
</script>
