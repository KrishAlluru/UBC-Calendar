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
  display: flex;
  padding: 1rem;
  overflow-y: auto;
  background: rgb(0 33 69 / 22%);
  backdrop-filter: blur(2px);
}

.overlay-panel {
  box-sizing: border-box;
  width: min(100%, 42rem);
  /* auto margins centre the panel without pushing its top off screen when it is taller than the window */
  margin: auto;
  /* 100vh on phones counts the space under the address bar, which hid the bottom of the form (and its cancel button).
     Dvh is only the part you can see */
  max-height: calc(100vh - 2rem);
  max-height: calc(100dvh - 2rem);
  overflow-y: auto;
  overscroll-behavior: contain;
  border-radius: var(--app-radius-lg);
  background: var(--app-bg);
  box-shadow: 0 12px 40px rgb(0 33 69 / 18%);
}
</style>