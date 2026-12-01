<template>
  <section class="cb-phone-summary" aria-label="工作手机状态">
    <div class="cb-phone-summary-head">
      <h3>工作手机状态</h3>
      <span class="cb-phone-summary-status" :class="{ 'is-online': view.online }">{{ view.status }}</span>
    </div>
    <dl class="cb-phone-summary-grid">
      <div v-for="[label, value] in view.rows" :key="label"><dt>{{ label }}</dt><dd>{{ value }}</dd></div>
    </dl>
  </section>
</template>

<script setup>
import { computed } from 'vue'
import { phoneTelemetry } from '../../callbridge/phoneTelemetry'
const props = defineProps({ snapshot: Object, failed: Boolean })
const view = computed(() => phoneTelemetry(props.snapshot, props.failed))
</script>
