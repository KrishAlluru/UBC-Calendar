<script setup>
/**
 * EventView: represents a single interactive event card to be displayed in DayView.
 *
 * Props:
 *   event: object      the data to generate this interactive event card
 *
 * Emits:
 *   mark-done(completed)  requested completed state
 *   vote(vote)         vote: 1 | 0 | -1;
 *                      set the user's vote
 *   delete()           request to delete the event
 */
import { computed } from 'vue';
import { ThumbsUp, ThumbsDown, Trash, TriangleAlert, Users, FileText, Clock, CheckCheck, Circle, CircleCheck } from '@lucide/vue';


const props = defineProps({
  event: {
    type: Object,
    required: true
  }
})

const emit = defineEmits(["mark-done", "vote", "delete"])

const TYPE_LABELS = { deadline: "Deadline", exam: "Exam", studySession: "Study session" }
const TYPE_ICONS = { deadline: Clock, exam: FileText, studySession: Users }

const fields = computed(() => props.event.typeFields ?? {})
const isDeadline = computed(() => props.event.type === "deadline")
const isSession = computed(() => props.event.type === "studySession")
const typeIcon = computed(() => TYPE_ICONS[props.event.type])
const typeLabel = computed(() => TYPE_LABELS[props.event.type] ?? props.event.type)
const time = computed(() => isDeadline.value ? fields.value.dueAt : fields.value.startAt)

// a deadline's link and an online session's locationOrLink are urls, anything else is a place
const link = computed(() => {
  if (isDeadline.value) return fields.value.link
  if (fields.value.format === "online") return fields.value.locationOrLink
  return null
})
const place = computed(() => link.value ? null : (fields.value.location ?? fields.value.locationOrLink))


function hostOf(url) {
  try { return new URL(url).hostname } catch { return url }
}

const voteStates = {
  NONE: 0,
  ENDORSE: 1,
  DELETE: -1
}

const joined = computed(() => props.event.myVote === voteStates.ENDORSE)

// Interprets input from the toggleable buttons to a single vote
// Requires: param button is either voteButtons.ENDORSE or voteButtons.DELETE
function select(button) {
  // If the selected button is pressed again, clear vote
  if (props.event.myVote === button) {
    emit("vote", voteStates.NONE)
  }
  // Otherwise, accept as is
  else {
    emit("vote", button)
  }
}

const trustedSites = [
  "ubc.ca",
  "ubc.ca1.qualtrics.com",
  "us.prairielearn.com",
  "us.prairietest.com",
  "classroom50.org",
  // only this one craft.me site; other craft.me sites stay untrusted
  "ubc-ece.craft.me"
]

// Returns true if the url matches the list of trusted sites (see above); false otherwise
function checkLink(link) {
  console.log(link)
  try { var url = new URL(link) } catch (e) { console.log(e); return false }
  console.log(url)
  if (url.protocol !== "https:") return false
  return trustedSites.some( (p) => (url.hostname === p || url.hostname.endsWith("." + p)))
}

function openLink(link) {
  if (checkLink(link) || confirm("Are you sure you want to follow this link?\n" + link)) {
    window.open(link, '_blank', 'noopener,noreferrer')
  }
}

</script>

<template>
  <!-- a mail-style list row: one fact per line, the time top right, and a control at each end -->
  <article class="event" :class="`event--${props.event.type}`" aria-label="Event details">
    <div class="lead">
      <button v-if="isDeadline"
        type="button"
        class="done"
        :aria-pressed="Boolean(fields.completed)"
        :aria-label="fields.completed ? 'Mark not done' : 'Mark done'"
        @click="emit('mark-done', !props.event.typeFields.completed)"
      >
        <CircleCheck v-if="fields.completed" :size="20" />
        <Circle v-else :size="20" />
      </button>
      <component :is="typeIcon" v-else-if="typeIcon" :size="20" role="img" :aria-label="typeLabel" />
    </div>

    <h2 :class="{ completed: fields.completed }">
      {{ props.event.name }}
      <CheckCheck v-if="props.event.confirmed && !isSession" class="confirmed" :size="16" role="img" aria-label="Confirmed" />
    </h2>

    <time class="when">{{ time }}<template v-if="!isDeadline && fields.endAt">–{{ fields.endAt }}</template></time>

    <p class="detail course">{{ props.event.course }}</p>

    <p v-if="place || link" class="detail where">
      <template v-if="place">{{ place }}</template>
      <button v-else type="button" class="link" :title="link" @click="openLink(link)">
        <TriangleAlert v-if="!checkLink(link)" :size="16" class="untrusted" />{{ hostOf(link) }}
      </button>
    </p>

    <div class="trail">
      <template v-if="isSession">
        <div class="votes" :class="{ flush: !props.event.mine }">
          <span class="count">{{ props.event.score ?? 0 }} going</span>
          <button v-if="!props.event.mine"
            type="button"
            class="rsvp"
            :class="{ joined: joined }"
            @click="select(voteStates.ENDORSE)"
          >
            {{ joined ? 'Leave' : 'Join' }}
          </button>
          <button v-else type="button" class="icon flag" aria-label="Delete study session" title="Delete study session" @click="emit('delete')">
            <Trash :size="20" />
          </button>
        </div>
      </template>

      <div v-else class="votes">
        <button
          type="button"
          class="icon endorse"
          :aria-pressed="props.event.myVote === voteStates.ENDORSE"
          aria-label="Endorse"
          title="Endorse"
          @click="select(voteStates.ENDORSE)"
        >
          <ThumbsUp :size="20" :fill="props.event.myVote === voteStates.ENDORSE ? 'currentColor' : 'none'" />
        </button>
        <span class="score" aria-label="Score">{{ props.event.score ?? 0 }}</span>
        <button
          type="button"
          class="icon flag"
          :aria-pressed="props.event.myVote === voteStates.DELETE"
          aria-label="Mark for deletion"
          title="Mark for deletion"
          @click="select(voteStates.DELETE)"
        >
          <ThumbsDown :size="20" :fill="props.event.myVote === voteStates.DELETE ? 'currentColor' : 'none'" />
        </button>
      </div>
    </div>
  </article>
</template>

<style scoped>
.event {
  display: grid;
  grid-template-columns: 40px minmax(0, 1fr) auto;
  grid-template-areas:
    "lead name   when"
    "lead course trail"
    "lead where  trail";
  grid-template-rows: auto auto 1fr;
  align-items: center;
  column-gap: 4px;
  padding: 12px 0;
  font-size: var(--app-text-sub);
  line-height: 1.25rem;
  color: var(--app-fg-muted);
}

h2 { grid-area: name; }
.course { grid-area: course; }
.where { grid-area: where; }
.trail { grid-area: trail; justify-self: end; }

.when {
  grid-area: when;
  justify-self: end;
  font-variant-numeric: tabular-nums;
}

/* pulled left so the 20px icon, not its 40px tap area, lines up with the day title */
.lead {
  grid-area: lead;
  display: grid;
  place-items: center;
  margin-left: -10px;
}

h2 {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0;
  font-size: var(--app-text-body);
  font-weight: var(--app-weight-strong);
  line-height: 1.375rem;
  color: var(--app-fg);
}

h2.completed {
  color: var(--app-fg-muted);
  text-decoration: line-through;
}

.confirmed {
  flex: none;
  color: var(--app-status);
}

.detail {
  margin: 0;
  overflow-wrap: anywhere;
}

.link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-height: 0;
  padding: 0;
  border: 0;
  background: transparent;
  font: inherit;
  color: inherit;
  text-decoration: underline;
  text-underline-offset: 2px;
}

/* the link stays one text line tall, but its tap area is padded out to 40x40 (#9) */
.link {
  position: relative;
}

.link::after {
  content: "";
  position: absolute;
  left: 50%;
  top: 50%;
  width: max(100%, 40px);
  height: 40px;
  transform: translate(-50%, -50%);
}

.link:hover {
  background: transparent;
  color: var(--app-fg);
}

.untrusted { color: var(--app-danger); }

.trail {
  display: flex;
  align-items: center;
}

/* touch targets are at least 40x40px (#9) */
.trail button,
.done {
  height: 40px;
  min-height: 40px;
  white-space: nowrap;
}

.done,
.icon {
  width: 40px;
  padding: 0;
  display: grid;
  place-items: center;
  border: 0;
  background: transparent;
  color: var(--app-fg-muted);
}

.done:hover,
.endorse:hover,
.flag:hover {
  background: var(--app-hover);
  color: var(--app-fg);
}

.done[aria-pressed="true"],
.done[aria-pressed="true"]:hover,
.endorse[aria-pressed="true"],
.endorse[aria-pressed="true"]:hover {
  border: 0;
  background: transparent;
  color: var(--app-primary);
}

.flag[aria-pressed="true"],
.flag[aria-pressed="true"]:hover {
  border: 0;
  background: transparent;
  color: var(--app-danger);
}

/* filled while it offers to join, outlined once leaving is all it does.
   The label names the action, so it needs no aria-pressed */
.trail .rsvp {
  position: relative;
  height: 32px;
  min-height: 32px;
  padding: 0 12px;
  border: var(--app-line) solid var(--app-primary);
  background: var(--app-primary);
  color: var(--app-primary-fg);
}

.trail .rsvp:hover {
  background: var(--app-primary-over);
  border-color: var(--app-primary-over);
  color: var(--app-primary-fg);
}

.trail .rsvp.joined {
  border-color: var(--app-border-strong);
  background: var(--app-bg);
  color: var(--app-fg-soft);
}

.trail .rsvp.joined:hover {
  background: var(--app-hover);
  border-color: var(--app-border-hover);
}

/* the drawn button is 32px so it sits inside the row, the tap area still reaches 40px (#9) */
.rsvp::after {
  content: "";
  position: absolute;
  inset: -5px 0;
}

.count {
  margin-right: 10px;
  font-variant-numeric: tabular-nums;
}

/* pulled right so the thumb icon, not its tap area, lines up with the close button */
.votes {
  display: flex;
  align-items: center;
  margin-right: -10px;
}

/* a bordered button already has a visible edge, so it lines up with the time above instead */
.votes.flush {
  margin-right: 0;
}

/* the score overlaps the thumbs' padding so the pair reads as one control */
.score {
  position: relative;
  z-index: 1;
  pointer-events: none;
  margin: 0 -8px;
  min-width: 1.5em;
  text-align: center;
  font-variant-numeric: tabular-nums;
}
</style>
