<script lang="ts">
  import Icon from '../lib/components/Icon.svelte'
  import { bookNames, plan as loadPlan, planIndex, verses } from '../lib/data/content.ts'
  import { nextIndex, resolvePlan, type Plan, type Section } from '../lib/data/plan.ts'
  import { store } from '../lib/data/store.svelte.ts'
  import { versesRead } from '../lib/data/types.ts'
  import { feedback } from '../lib/audio/feedback.ts'
  import { confetti } from '../lib/ui/confetti.svelte.ts'
  import { router } from '../lib/router.svelte.ts'

  /**
   * „Nur 1 Vers“ – the lowest possible bar: one verse of the next section. Reading it fulfils the daily minimum.
   * Day by day it walks through the section (settings.versePos); the last verse finishes the section like a reading
   * session (garden, cards, re-read run) – only the questions are left out. A whole-section session resets the cursor.
   */
  interface State {
    loading: boolean; text: string; ref: string; sectionTitle: string; planFinished: boolean
    /** 1-based position of this verse in its section, and the section's verse count. */
    number: number; count: number
  }
  let st = $state<State>({ loading: true, text: '', ref: '', sectionTitle: '', planFinished: false, number: 1, count: 1 })
  let done = $state(false)
  /** This was the section's last verse: the section is now finished, verse by verse. */
  let sectionFinished = $state(false)
  let newCards = $state<string[]>([])
  /** Verses read on this screen so far (for „Noch ein Vers“). */
  let readHere = $state(0)
  let plan: Plan | null = null
  let section: Section | null = null

  async function load() {
    const settings = store.settings
    const planId = resolvePlan(await planIndex(), settings.activePlan)
    plan = await loadPlan(planId)
    section = plan.sections[nextIndex(plan, store.doneIds(planId), settings.rereads[planId])] ?? null
    if (!section) { st = { ...st, loading: false, planFinished: true }; return }
    const all = (await Promise.all(section.refs.map((r) => verses(r.book, r.chapter, r.from, r.to)))).flat()
    const pos = Math.min(Math.max(versesRead(settings, planId, section.id), 0), all.length - 1)
    const v = all[pos]
    const names = await bookNames()
    st = { loading: false, text: v.text, ref: `${names.get(v.book)} ${v.chapter},${v.verse}`, sectionTitle: section.title, planFinished: false, number: pos + 1, count: all.length }
  }

  void load()

  function markRead() {
    if (done || !plan || !section) return
    const p = plan, s = section
    done = true
    readHere++
    store.logReading(1, 0)
    if (st.number >= st.count) {
      sectionFinished = true
      newCards = store.finishSection(p, s).map((id) => p.cards?.find((c) => c.id === id)?.name).filter((n): n is string => !!n)
    } else {
      store.updateSettings((cur) => ({ ...cur, versePos: { ...cur.versePos, [p.id]: { section: s.id, pos: st.number } } }))
    }
    feedback.sectionDone()
    confetti.fire()
  }

  /** „Noch ein Vers“: the next one right here. */
  function another() {
    done = false
    sectionFinished = false
    newCards = []
    st = { ...st, loading: true }
    void load()
  }
</script>

<div class="page">
  <div class="bar"><button class="icon-btn" onclick={() => router.home()} aria-label="Schließen"><Icon name="close" /></button></div>
  {#if st.loading}
    <div class="spinner"></div>
  {:else if st.planFinished}
    <div class="content stack-16" style="align-items:center;padding-top:30dvh">
      <p class="t-tl center">Dieser Plan ist schon ganz gelesen.</p>
      <button class="btn" style="width:auto" onclick={() => router.replace('plans')}>Wohin als Nächstes?</button>
    </div>
  {:else}
    <div class="content stack-20" style="padding:16px 28px 24px">
      <p class="t-ll primary">{readHere === 0 || (done && readHere === 1) ? 'Dein Vers für heute' : 'Noch ein Vers'}</p>
      <p class="bible" style="font-size:calc(22.8px * var(--text-scale));line-height:calc(36px * var(--text-scale));margin:0">{st.text}</p>
      <p class="t-bm muted">{st.ref}</p>
      {#if st.count > 1}
        <div class="stack-6">
          <p class="t-bs muted">Vers {st.number} von {st.count} · „{st.sectionTitle}“</p>
          <div class="track"><div class="fill" style="width:{(st.number / st.count) * 100}%"></div></div>
        </div>
      {/if}
      <div style="height:8px"></div>
      {#if !done}
        <button class="btn tall" onclick={markRead}><Icon name="check" />Gelesen</button>
      {:else if sectionFinished}
        <div class="stack-12 enter">
          <p class="t-tl">{st.count > 1 ? 'Abschnitt geschafft – Vers für Vers!' : 'Abschnitt geschafft!'}</p>
          <p class="muted" style="margin:0">„{st.sectionTitle}“ ist fertig gelesen und zählt für deinen Garten.</p>
          {#if newCards.length}<p class="muted" style="margin:0">Neu in deiner Sammlung: {newCards.join(', ')}</p>{/if}
          <button class="btn outline" onclick={another}>Noch ein Vers</button>
          <button class="btn text" style="align-self:center" onclick={() => router.home()}>Fertig</button>
        </div>
      {:else}
        <div class="stack-12 enter">
          <p class="t-tl">Geschafft – das reicht für heute.</p>
          <p class="muted" style="margin:0">Beim nächsten Mal geht es mit Vers {st.number + 1} weiter.</p>
          <button class="btn outline" onclick={another}>Noch ein Vers</button>
          <button class="btn outline" onclick={() => router.replace('session')}>Ganzen Abschnitt lesen</button>
          <button class="btn text" style="align-self:center" onclick={() => router.home()}>Fertig</button>
        </div>
      {/if}
    </div>
  {/if}
</div>

<style>
  .bar { padding: calc(var(--safe-top) + 8px) 8px 0; }
  .stack-20 { display: flex; flex-direction: column; gap: 20px; }
  .stack-6 { display: flex; flex-direction: column; gap: 6px; }
  .track { height: 4px; border-radius: 2px; background: var(--surface-container); box-shadow: inset 0 0 0 1px color-mix(in srgb, var(--outline) 25%, transparent); overflow: hidden; }
  .fill { height: 100%; border-radius: 2px; background: var(--primary); }
</style>
