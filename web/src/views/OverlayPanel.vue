<!-- An overlay panel container shared between all of the popup views,
 i.e AddView, DayView and FilterView -->
<template>
  <Teleport to="body">
    <div class="overlay-backdrop">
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
  background: rgb(0 0 0 / 50%);
}

.overlay-panel {
  box-sizing: border-box;
  width: min(100%, 42rem);
  max-height: calc(100vh - 2rem);
  overflow: auto;
  padding: 1.5rem;
  border-radius: 0.5rem;
  background: white;
  box-shadow: 0 0.5rem 2rem rgb(0 0 0 / 25%);
}
</style>