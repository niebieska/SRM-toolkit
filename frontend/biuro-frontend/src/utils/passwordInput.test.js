import { readFile } from 'node:fs/promises'
import { test } from 'node:test'
import assert from 'node:assert/strict'
import { compileScript, parse } from '@vue/compiler-sfc'
import { createRenderer, nextTick } from 'vue'

async function loadPasswordInput() {
  const file = new URL('../components/PasswordInput.vue', import.meta.url)
  const { descriptor } = parse(await readFile(file, 'utf8'))
  const source = compileScript(descriptor, { id: 'PasswordInput-test', inlineTemplate: true }).content
    .replace(/from ["']vue["']/g, `from '${import.meta.resolve('vue')}'`)
  return (await import(`data:text/javascript;base64,${Buffer.from(source).toString('base64')}#${Math.random()}`)).default
}

function makeRenderer() {
  const node = (tag, text = '') => ({ tag, text, props: {}, children: [], parent: null })
  return createRenderer({
    createElement: tag => node(tag),
    createText: text => node('#text', text),
    createComment: text => node('#comment', text),
    setText: (target, text) => { target.text = text },
    setElementText: (target, text) => { target.text = text; target.children = [] },
    patchProp: (target, key, _previous, value) => { target.props[key] = value },
    insert: (child, parent, anchor = null) => {
      child.parent = parent
      const index = anchor ? parent.children.indexOf(anchor) : -1
      if (index < 0) parent.children.push(child)
      else parent.children.splice(index, 0, child)
    },
    remove: child => {
      const index = child.parent?.children.indexOf(child)
      if (index >= 0) child.parent.children.splice(index, 1)
      child.parent = null
    },
    parentNode: target => target.parent,
    nextSibling: target => {
      const siblings = target.parent?.children || []
      return siblings[siblings.indexOf(target) + 1] || null
    },
  })
}

function find(node, tag) {
  if (node.tag === tag) return node
  for (const child of node.children) {
    const result = find(child, tag)
    if (result) return result
  }
  return null
}

test('password input toggles visibility, retains value, and exposes accessible controls', async () => {
  const updates = []
  const component = await loadPasswordInput()
  const app = makeRenderer().createApp(component, {
    label: 'Hasło',
    modelValue: 'Secret123',
    autocomplete: 'current-password',
    'onUpdate:modelValue': value => updates.push(value),
  })
  const container = { children: [] }

  app.mount(container)
  try {
    const input = find(container, 'input')
    const label = find(container, 'label')
    const button = find(container, 'button')

    assert.ok(input)
    assert.equal(input.props.type, 'password')
    assert.equal(input.props.value, 'Secret123')
    assert.equal(input.props.autocomplete, 'current-password')
    assert.equal(label.text, 'Hasło')
    assert.equal(label.props.for, input.props.id)
    assert.equal(button.props['aria-label'], 'Pokaż hasło')
    assert.equal(button.props['aria-pressed'], false)

    button.props.onClick()
    await nextTick()
    assert.equal(input.props.type, 'text')
    assert.equal(input.props.value, 'Secret123')
    assert.equal(button.props['aria-label'], 'Ukryj hasło')
    assert.equal(button.props['aria-pressed'], true)

    input.props.onInput({ target: { value: 'Updated123' } })
    assert.deepEqual(updates, ['Updated123'])

    button.props.onClick()
    await nextTick()
    assert.equal(input.props.type, 'password')
    assert.equal(button.props['aria-label'], 'Pokaż hasło')
  } finally {
    app.unmount()
  }
})
