<!-- An overlay panel container shared between all of the popup views,
 i.e AddView, DayView and FilterView -->
<script setup>
const emit = defineEmits(['close'])

// checked on press as well as release, so a drag that starts inside the panel and ends outside doesn't close it
let pressedBackdrop = false

function press(e) {
  pressedBackdrop = e.target === e.currentTarget
}

function release(e) {
  if (pressedBackdrop && e.target === e.currentTarget) emit('close')
}
</script>

<template>
  <Teleport to="body">
    <div class="overlay-backdrop"
      @mousedown="press"
      @click="release">
      <div
        class="overlay-panel"
        role="dialog"
        aria-modal="true"
        aria-label="Overlay panel"
      >
        <slot/>
      </div>
    </div>
  </Teleport>
</template>

<style>
.overlay-backdrop {
  position: fixed;
  inset: 0;
  z-index: 1000;
  display: grid;
  place-items: center;
  padding: 1rem;
  background: rgb(0 33 69 / 22%);
  backdrop-filter: blur(2px);
}

.overlay-panel {
  box-sizing: border-box;
  width: min(100%, 42rem);
  max-height: calc(100vh - 2rem);
  overflow: auto;
  border-radius: var(--app-radius-lg);
  background: var(--app-bg);
  box-shadow: 0 12px 40px rgb(0 33 69 / 18%);
}
</style>