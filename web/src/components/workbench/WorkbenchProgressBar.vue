<template>
  <div class="wb-progress-wrap">
    <div class="progress-track">
      <div
        v-for="step in model.steps"
        :key="step.key"
        class="progress-step"
        :class="{
          done: step.status === 'done',
          current: step.status === 'current',
          paused: step.status === 'paused',
          cancelled: step.status === 'cancelled',
          skipped: step.status === 'skipped'
        }"
      >
        <span class="step-dot">
          <template v-if="step.status === 'done'">✓</template>
          <template v-else-if="step.status === 'skipped'">—</template>
          <template v-else>{{ step.index }}</template>
        </span>
        <span class="step-label">{{ step.label }}</span>
        <span class="step-time">{{ step.time }}</span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { buildEightStepProgress } from '../../status'

const props = defineProps({
  problem: { type: Object, required: true }
})

const model = computed(() => buildEightStepProgress(props.problem))
</script>
