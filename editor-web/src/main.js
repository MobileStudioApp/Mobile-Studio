import { EditorState, StateEffect, Compartment } from "@codemirror/state";
import {
  EditorView,
  keymap,
  lineNumbers,
  highlightActiveLineGutter,
  highlightSpecialChars,
  drawSelection,
  dropCursor,
  highlightActiveLine,
} from "@codemirror/view";
import {
  defaultKeymap,
  history,
  historyKeymap,
  indentWithTab,
  undo,
  redo,
  indentMore,
  indentLess,
} from "@codemirror/commands";
import {
  indentOnInput,
  bracketMatching,
  foldGutter,
  foldKeymap,
  syntaxHighlighting,
  HighlightStyle,
  StreamLanguage,
  indentUnit,
} from "@codemirror/language";
import {
  closeBrackets,
  closeBracketsKeymap,
  autocompletion,
  completionKeymap,
  completeAnyWord,
  snippetCompletion,
} from "@codemirror/autocomplete";
import {
  searchKeymap,
  highlightSelectionMatches,
  openSearchPanel,
} from "@codemirror/search";
import { tags as t } from "@lezer/highlight";

import { javascript } from "@codemirror/lang-javascript";
import { python } from "@codemirror/lang-python";
import { cpp } from "@codemirror/lang-cpp";
import { java } from "@codemirror/lang-java";
import { html } from "@codemirror/lang-html";
import { css } from "@codemirror/lang-css";
import { json } from "@codemirror/lang-json";
import { markdown } from "@codemirror/lang-markdown";
import { xml } from "@codemirror/lang-xml";
import { rust } from "@codemirror/lang-rust";
import { sql } from "@codemirror/lang-sql";
import { yaml } from "@codemirror/lang-yaml";
import { go } from "@codemirror/lang-go";
import { kotlin, csharp, scala, dart } from "@codemirror/legacy-modes/mode/clike";
import { shell } from "@codemirror/legacy-modes/mode/shell";
import { lua } from "@codemirror/legacy-modes/mode/lua";
import { toml } from "@codemirror/legacy-modes/mode/toml";
import { ruby } from "@codemirror/legacy-modes/mode/ruby";
import { swift } from "@codemirror/legacy-modes/mode/swift";
import { properties } from "@codemirror/legacy-modes/mode/properties";
import { dockerFile } from "@codemirror/legacy-modes/mode/dockerfile";

const BASE_DARK = {
  background: "#17191f",
  foreground: "#f2f4f8",
  selection: "#3a4a68",
  cursor: "#65a9ff",
  gutter: "#697181",
  lineHighlight: "#1e2129",
  accent: "#65a9ff",
  keyword: "#c678dd",
  string: "#98c379",
  comment: "#7f8796",
  number: "#d19a66",
  function: "#61afef",
  type: "#e5c07b",
  property: "#e06c75",
  operator: "#56b6c2",
  panel: "#20232b",
  panelText: "#e7eaf0",
};

const BASE_LIGHT = {
  background: "#ffffff",
  foreground: "#0b0d12",
  selection: "#cfe3ff",
  cursor: "#2563eb",
  gutter: "#9ca3af",
  lineHighlight: "#f3f4f6",
  accent: "#2563eb",
  keyword: "#8250df",
  string: "#0a7d3b",
  comment: "#6b7280",
  number: "#b45309",
  function: "#0550ae",
  type: "#953800",
  property: "#cf222e",
  operator: "#0e7490",
  panel: "#f3f4f6",
  panelText: "#1f2430",
};

const languageFactories = {
  javascript: () => javascript(),
  jsx: () => javascript({ jsx: true }),
  typescript: () => javascript({ typescript: true }),
  tsx: () => javascript({ typescript: true, jsx: true }),
  python: () => python(),
  cpp: () => cpp(),
  c: () => cpp(),
  java: () => java(),
  html: () => html(),
  css: () => css(),
  json: () => json(),
  markdown: () => markdown(),
  xml: () => xml(),
  rust: () => rust(),
  sql: () => sql(),
  yaml: () => yaml(),
  go: () => go(),
  kotlin: () => StreamLanguage.define(kotlin),
  csharp: () => StreamLanguage.define(csharp),
  scala: () => StreamLanguage.define(scala),
  dart: () => StreamLanguage.define(dart),
  shell: () => StreamLanguage.define(shell),
  lua: () => StreamLanguage.define(lua),
  toml: () => StreamLanguage.define(toml),
  ruby: () => StreamLanguage.define(ruby),
  swift: () => StreamLanguage.define(swift),
  properties: () => StreamLanguage.define(properties),
  dockerfile: () => StreamLanguage.define(dockerFile),
};

const languageCache = new Map();

function languageExtension(name) {
  const factory = languageFactories[name];
  if (!factory) return [];
  if (!languageCache.has(name)) languageCache.set(name, factory());
  return languageCache.get(name);
}

const globals = {
  dark: true,
  fontSize: 14,
  wordWrap: false,
  tabSize: 4,
  palette: null,
  snippets: [],
};

const docs = new Map();
let activeId = null;
let view = null;
let lastCursorKey = "";

function native() {
  return window.Android || null;
}

function notify(method, ...args) {
  const bridge = native();
  if (bridge && typeof bridge[method] === "function") {
    try {
      bridge[method](...args);
    } catch (e) {}
  }
}

function currentPalette() {
  const base = globals.dark ? BASE_DARK : BASE_LIGHT;
  return Object.assign({}, base, globals.palette || {});
}

function buildTheme() {
  const p = currentPalette();
  const dark = globals.dark;
  const chrome = EditorView.theme(
    {
      "&": {
        color: p.foreground,
        backgroundColor: p.background,
        height: "100%",
        fontSize: globals.fontSize + "px",
      },
      ".cm-scroller": {
        fontFamily: "ui-monospace, 'Roboto Mono', Menlo, Consolas, monospace",
        lineHeight: "1.5",
      },
      ".cm-content": { color: p.foreground, caretColor: p.cursor, padding: "6px 0 64px 0" },
      ".cm-line": { color: p.foreground },
      ".cm-cursor, .cm-dropCursor": { borderLeftColor: p.cursor, borderLeftWidth: "2px" },
      "&.cm-focused > .cm-scroller > .cm-selectionLayer .cm-selectionBackground, .cm-selectionBackground, .cm-content ::selection":
        { backgroundColor: p.selection },
      ".cm-gutters": {
        backgroundColor: p.background,
        color: p.gutter,
        border: "none",
      },
      ".cm-activeLine": { backgroundColor: p.lineHighlight },
      ".cm-activeLineGutter": { backgroundColor: p.lineHighlight, color: p.foreground },
      ".cm-selectionMatch": { backgroundColor: p.selection },
      "&.cm-focused .cm-matchingBracket": {
        backgroundColor: p.selection,
        outline: "1px solid " + p.accent,
      },
      ".cm-foldPlaceholder": {
        backgroundColor: p.lineHighlight,
        border: "none",
        color: p.gutter,
      },
      ".cm-panels": { backgroundColor: p.panel, color: p.panelText },
      ".cm-panels.cm-panels-top": { borderBottom: "1px solid " + p.selection },
      ".cm-panel.cm-search": { padding: "6px 8px" },
      ".cm-panel.cm-search input, .cm-panel.cm-search button": {
        fontSize: "14px",
        margin: "2px",
        padding: "6px 8px",
        borderRadius: "6px",
      },
      ".cm-panel.cm-search input": {
        backgroundColor: p.background,
        color: p.foreground,
        border: "1px solid " + p.selection,
      },
      ".cm-panel.cm-search button": {
        backgroundColor: p.selection,
        color: p.panelText,
        border: "none",
        backgroundImage: "none",
      },
      ".cm-panel.cm-search label": { fontSize: "13px" },
      ".cm-searchMatch": { backgroundColor: p.selection, outline: "1px solid " + p.accent },
      ".cm-tooltip": {
        backgroundColor: p.panel,
        color: p.panelText,
        border: "1px solid " + p.selection,
        borderRadius: "8px",
      },
      ".cm-tooltip-autocomplete > ul > li": { padding: "6px 10px", fontSize: "14px" },
      ".cm-tooltip-autocomplete ul li[aria-selected]": {
        backgroundColor: p.selection,
        color: p.panelText,
      },
    },
    { dark }
  );

  const highlight = HighlightStyle.define([
    { tag: [t.keyword, t.modifier, t.controlKeyword, t.operatorKeyword], color: p.keyword },
    { tag: [t.string, t.special(t.string), t.regexp], color: p.string },
    { tag: [t.comment, t.lineComment, t.blockComment, t.docComment], color: p.comment, fontStyle: "italic" },
    { tag: [t.number, t.bool, t.null, t.atom], color: p.number },
    { tag: [t.function(t.variableName), t.function(t.propertyName), t.macroName], color: p.function },
    { tag: [t.typeName, t.className, t.namespace], color: p.type },
    { tag: [t.propertyName, t.attributeName, t.definition(t.variableName)], color: p.property },
    { tag: [t.operator, t.punctuation, t.separator], color: p.operator },
    { tag: [t.tagName], color: p.property },
    { tag: [t.heading], color: p.keyword, fontWeight: "bold" },
    { tag: [t.strong], fontWeight: "bold" },
    { tag: [t.emphasis], fontStyle: "italic" },
    { tag: [t.link, t.url], color: p.accent, textDecoration: "underline" },
    { tag: [t.invalid], color: "#ff5555" },
  ]);

  return [chrome, syntaxHighlighting(highlight)];
}

function snippetSource(languageName) {
  const entries = globals.snippets.filter(
    (s) => !s.language || s.language === "*" || s.language === languageName
  );
  if (entries.length === 0) return null;
  const options = entries.map((s) =>
    snippetCompletion(s.body, {
      label: s.prefix,
      detail: s.label || "snippet",
      type: "text",
      boost: 99,
    })
  );
  return (context) => {
    const word = context.matchBefore(/[\w$@.-]+/);
    if (!word && !context.explicit) return null;
    return { from: word ? word.from : context.pos, options, validFor: /^[\w$@.-]*$/ };
  };
}

function buildExtensions(languageName) {
  const extensions = [
    lineNumbers(),
    highlightActiveLineGutter(),
    highlightSpecialChars(),
    history(),
    foldGutter(),
    drawSelection(),
    dropCursor(),
    EditorState.allowMultipleSelections.of(true),
    indentOnInput(),
    bracketMatching(),
    closeBrackets(),
    autocompletion({ activateOnTyping: true, maxRenderedOptions: 40 }),
    highlightActiveLine(),
    highlightSelectionMatches(),
    EditorState.tabSize.of(globals.tabSize),
    indentUnit.of(" ".repeat(globals.tabSize)),
    EditorView.contentAttributes.of({
      autocapitalize: "off",
      autocorrect: "off",
      spellcheck: "false",
      autocomplete: "off",
    }),
    keymap.of([
      ...closeBracketsKeymap,
      ...defaultKeymap,
      ...searchKeymap,
      ...historyKeymap,
      ...foldKeymap,
      ...completionKeymap,
      indentWithTab,
      {
        key: "Mod-s",
        run: () => {
          notify("onSaveShortcut");
          return true;
        },
      },
    ]),
    buildTheme(),
    languageExtension(languageName),
    EditorState.languageData.of(() => [{ autocomplete: completeAnyWord }]),
    EditorView.updateListener.of(onUpdate),
  ];
  if (globals.wordWrap) extensions.push(EditorView.lineWrapping);
  const source = snippetSource(languageName);
  if (source) extensions.push(EditorState.languageData.of(() => [{ autocomplete: source }]));
  return extensions;
}

function onUpdate(update) {
  if (activeId === null) return;
  const doc = docs.get(activeId);
  if (!doc) return;
  if (update.docChanged) {
    const dirty = !update.state.doc.eq(doc.clean);
    if (dirty !== doc.dirty) {
      doc.dirty = dirty;
      notify("onDirty", activeId, dirty);
    }
  }
  if (update.selectionSet || update.docChanged) {
    const head = update.state.selection.main.head;
    const line = update.state.doc.lineAt(head);
    const selected = update.state.selection.main.to - update.state.selection.main.from;
    const key = line.number + ":" + (head - line.from) + ":" + selected;
    if (key !== lastCursorKey) {
      lastCursorKey = key;
      notify("onCursor", activeId, line.number, head - line.from + 1, selected);
    }
  }
}

function reportCursor() {
  if (!view || activeId === null) return;
  const sel = view.state.selection.main;
  const line = view.state.doc.lineAt(sel.head);
  lastCursorKey = line.number + ":" + (sel.head - line.from) + ":" + (sel.to - sel.from);
  notify("onCursor", activeId, line.number, sel.head - line.from + 1, sel.to - sel.from);
}

function saveActiveState() {
  if (activeId !== null && view) {
    const doc = docs.get(activeId);
    if (doc) doc.state = view.state;
  }
}

function openDoc(id, text, languageName) {
  saveActiveState();
  let doc = docs.get(id);
  if (!doc) {
    const state = EditorState.create({ doc: text, extensions: buildExtensions(languageName) });
    doc = { state, language: languageName, clean: state.doc, dirty: false };
    docs.set(id, doc);
  }
  activeId = id;
  view.setState(doc.state);
  reportCursor();
  view.focus();
}

function activate(id) {
  const doc = docs.get(id);
  if (!doc) return;
  saveActiveState();
  activeId = id;
  view.setState(doc.state);
  reportCursor();
  view.focus();
}

function closeDoc(id) {
  docs.delete(id);
  if (activeId === id) {
    activeId = null;
    view.setState(EditorState.create({ doc: "", extensions: buildExtensions("") }));
  }
}

function getText(id) {
  if (id === activeId && view) return view.state.doc.toString();
  const doc = docs.get(id);
  return doc ? doc.state.doc.toString() : null;
}

function markSaved(id) {
  const doc = docs.get(id);
  if (!doc) return;
  const current = id === activeId && view ? view.state : doc.state;
  doc.clean = current.doc;
  doc.dirty = false;
  notify("onDirty", id, false);
}

function reconfigureAll() {
  if (!view) return;
  saveActiveState();
  for (const [id, doc] of docs) {
    const effect = StateEffect.reconfigure.of(buildExtensions(doc.language));
    if (id === activeId) {
      view.dispatch({ effects: effect });
      doc.state = view.state;
    } else {
      doc.state = doc.state.update({ effects: effect }).state;
    }
  }
  const pal = currentPalette();
  const root = document.documentElement.style;
  root.setProperty("--bg", pal.background);
  root.setProperty("--fg", pal.foreground);
  root.setProperty("--gutter", pal.gutter);
}

function setConfig(json) {
  const cfg = JSON.parse(json);
  globals.dark = !!cfg.dark;
  globals.fontSize = cfg.fontSize || 14;
  globals.wordWrap = !!cfg.wordWrap;
  globals.tabSize = cfg.tabSize || 4;
  globals.palette = cfg.palette || null;
  globals.snippets = Array.isArray(cfg.snippets) ? cfg.snippets : [];
  reconfigureAll();
}

function insert(text) {
  if (!view) return;
  view.dispatch(view.state.replaceSelection(text), { scrollIntoView: true, userEvent: "input" });
  view.focus();
}

function gotoLine(line, column) {
  if (!view) return;
  const total = view.state.doc.lines;
  const number = Math.max(1, Math.min(total, line));
  const info = view.state.doc.line(number);
  const pos = Math.min(info.to, info.from + Math.max(0, (column || 1) - 1));
  view.dispatch({
    selection: { anchor: pos },
    effects: EditorView.scrollIntoView(pos, { y: "center" }),
  });
  view.focus();
}

function runCommand(name) {
  if (!view) return;
  switch (name) {
    case "undo":
      undo(view);
      break;
    case "redo":
      redo(view);
      break;
    case "find":
      openSearchPanel(view);
      break;
    case "indent":
      indentMore(view);
      break;
    case "outdent":
      indentLess(view);
      break;
    case "focus":
      view.focus();
      break;
  }
}

function diagnose() {
  const el = document.getElementById("diag");
  if (!el) return;
  const e = document.querySelector(".cm-editor");
  const c = document.querySelector(".cm-content");
  const g = document.querySelector(".cm-gutters");
  el.textContent =
    "cm " + (e ? e.offsetWidth + "x" + e.offsetHeight : "none") +
    " fg " + (c ? getComputedStyle(c).color : "-") +
    " gut " + (g ? getComputedStyle(g).backgroundColor : "-");
}

window.addEventListener("error", (event) => {
  const el = document.getElementById("diag");
  if (el) {
    el.style.color = "#ff6b6b";
    el.textContent = "JS error: " + event.message;
  }
});

function init() {
  view = new EditorView({
    state: EditorState.create({ doc: "", extensions: buildExtensions("") }),
    parent: document.getElementById("editor"),
  });
  window.Studio = {
    openDoc,
    activate,
    closeDoc,
    getText,
    markSaved,
    setConfig,
    insert,
    gotoLine,
    run: runCommand,
  };
  notify("onReady");
  setTimeout(diagnose, 1200);
  setInterval(diagnose, 5000);
}

init();
import { EditorState, StateEffect, Compartment } from "@codemirror/state";
import {
  EditorView,
  keymap,
  lineNumbers,
  highlightActiveLineGutter,
  highlightSpecialChars,
  drawSelection,
  dropCursor,
  highlightActiveLine,
} from "@codemirror/view";
import {
  defaultKeymap,
  history,
  historyKeymap,
  indentWithTab,
  undo,
  redo,
  indentMore,
  indentLess,
} from "@codemirror/commands";
import {
  indentOnInput,
  bracketMatching,
  foldGutter,
  foldKeymap,
  syntaxHighlighting,
  HighlightStyle,
  StreamLanguage,
  indentUnit,
} from "@codemirror/language";
import {
  closeBrackets,
  closeBracketsKeymap,
  autocompletion,
  completionKeymap,
  completeAnyWord,
  snippetCompletion,
} from "@codemirror/autocomplete";
import {
  searchKeymap,
  highlightSelectionMatches,
  openSearchPanel,
} from "@codemirror/search";
import { tags as t } from "@lezer/highlight";

import { javascript } from "@codemirror/lang-javascript";
import { python } from "@codemirror/lang-python";
import { cpp } from "@codemirror/lang-cpp";
import { java } from "@codemirror/lang-java";
import { html } from "@codemirror/lang-html";
import { css } from "@codemirror/lang-css";
import { json } from "@codemirror/lang-json";
import { markdown } from "@codemirror/lang-markdown";
import { xml } from "@codemirror/lang-xml";
import { rust } from "@codemirror/lang-rust";
import { sql } from "@codemirror/lang-sql";
import { yaml } from "@codemirror/lang-yaml";
import { go } from "@codemirror/lang-go";
import { kotlin, csharp, scala, dart } from "@codemirror/legacy-modes/mode/clike";
import { shell } from "@codemirror/legacy-modes/mode/shell";
import { lua } from "@codemirror/legacy-modes/mode/lua";
import { toml } from "@codemirror/legacy-modes/mode/toml";
import { ruby } from "@codemirror/legacy-modes/mode/ruby";
import { swift } from "@codemirror/legacy-modes/mode/swift";
import { properties } from "@codemirror/legacy-modes/mode/properties";
import { dockerFile } from "@codemirror/legacy-modes/mode/dockerfile";

const BASE_DARK = {
  background: "#17191f",
  foreground: "#f2f4f8",
  selection: "#3a4a68",
  cursor: "#65a9ff",
  gutter: "#697181",
  lineHighlight: "#1e2129",
  accent: "#65a9ff",
  keyword: "#c678dd",
  string: "#98c379",
  comment: "#7f8796",
  number: "#d19a66",
  function: "#61afef",
  type: "#e5c07b",
  property: "#e06c75",
  operator: "#56b6c2",
  panel: "#20232b",
  panelText: "#e7eaf0",
};

const BASE_LIGHT = {
  background: "#ffffff",
  foreground: "#0b0d12",
  selection: "#cfe3ff",
  cursor: "#2563eb",
  gutter: "#9ca3af",
  lineHighlight: "#f3f4f6",
  accent: "#2563eb",
  keyword: "#8250df",
  string: "#0a7d3b",
  comment: "#6b7280",
  number: "#b45309",
  function: "#0550ae",
  type: "#953800",
  property: "#cf222e",
  operator: "#0e7490",
  panel: "#f3f4f6",
  panelText: "#1f2430",
};

const languageFactories = {
  javascript: () => javascript(),
  jsx: () => javascript({ jsx: true }),
  typescript: () => javascript({ typescript: true }),
  tsx: () => javascript({ typescript: true, jsx: true }),
  python: () => python(),
  cpp: () => cpp(),
  c: () => cpp(),
  java: () => java(),
  html: () => html(),
  css: () => css(),
  json: () => json(),
  markdown: () => markdown(),
  xml: () => xml(),
  rust: () => rust(),
  sql: () => sql(),
  yaml: () => yaml(),
  go: () => go(),
  kotlin: () => StreamLanguage.define(kotlin),
  csharp: () => StreamLanguage.define(csharp),
  scala: () => StreamLanguage.define(scala),
  dart: () => StreamLanguage.define(dart),
  shell: () => StreamLanguage.define(shell),
  lua: () => StreamLanguage.define(lua),
  toml: () => StreamLanguage.define(toml),
  ruby: () => StreamLanguage.define(ruby),
  swift: () => StreamLanguage.define(swift),
  properties: () => StreamLanguage.define(properties),
  dockerfile: () => StreamLanguage.define(dockerFile),
};

const languageCache = new Map();

function languageExtension(name) {
  const factory = languageFactories[name];
  if (!factory) return [];
  if (!languageCache.has(name)) languageCache.set(name, factory());
  return languageCache.get(name);
}

const globals = {
  dark: true,
  fontSize: 14,
  wordWrap: false,
  tabSize: 4,
  palette: null,
  snippets: [],
};

const docs = new Map();
let activeId = null;
let view = null;
let lastCursorKey = "";

function native() {
  return window.Android || null;
}

function notify(method, ...args) {
  const bridge = native();
  if (bridge && typeof bridge[method] === "function") {
    try {
      bridge[method](...args);
    } catch (e) {}
  }
}

function currentPalette() {
  const base = globals.dark ? BASE_DARK : BASE_LIGHT;
  return Object.assign({}, base, globals.palette || {});
}

function buildTheme() {
  const p = currentPalette();
  const dark = globals.dark;
  const chrome = EditorView.theme(
    {
      "&": {
        color: p.foreground,
        backgroundColor: p.background,
        height: "100%",
        fontSize: globals.fontSize + "px",
      },
      ".cm-scroller": {
        fontFamily: "ui-monospace, 'Roboto Mono', Menlo, Consolas, monospace",
        lineHeight: "1.5",
      },
      ".cm-content": { color: p.foreground, caretColor: p.cursor, padding: "6px 0 64px 0" },
      ".cm-line": { color: p.foreground },
      ".cm-cursor, .cm-dropCursor": { borderLeftColor: p.cursor, borderLeftWidth: "2px" },
      "&.cm-focused > .cm-scroller > .cm-selectionLayer .cm-selectionBackground, .cm-selectionBackground, .cm-content ::selection":
        { backgroundColor: p.selection },
      ".cm-gutters": {
        backgroundColor: p.background,
        color: p.gutter,
        border: "none",
      },
      ".cm-activeLine": { backgroundColor: p.lineHighlight },
      ".cm-activeLineGutter": { backgroundColor: p.lineHighlight, color: p.foreground },
      ".cm-selectionMatch": { backgroundColor: p.selection },
      "&.cm-focused .cm-matchingBracket": {
        backgroundColor: p.selection,
        outline: "1px solid " + p.accent,
      },
      ".cm-foldPlaceholder": {
        backgroundColor: p.lineHighlight,
        border: "none",
        color: p.gutter,
      },
      ".cm-panels": { backgroundColor: p.panel, color: p.panelText },
      ".cm-panels.cm-panels-top": { borderBottom: "1px solid " + p.selection },
      ".cm-panel.cm-search": { padding: "6px 8px" },
      ".cm-panel.cm-search input, .cm-panel.cm-search button": {
        fontSize: "14px",
        margin: "2px",
        padding: "6px 8px",
        borderRadius: "6px",
      },
      ".cm-panel.cm-search input": {
        backgroundColor: p.background,
        color: p.foreground,
        border: "1px solid " + p.selection,
      },
      ".cm-panel.cm-search button": {
        backgroundColor: p.selection,
        color: p.panelText,
        border: "none",
        backgroundImage: "none",
      },
      ".cm-panel.cm-search label": { fontSize: "13px" },
      ".cm-searchMatch": { backgroundColor: p.selection, outline: "1px solid " + p.accent },
      ".cm-tooltip": {
        backgroundColor: p.panel,
        color: p.panelText,
        border: "1px solid " + p.selection,
        borderRadius: "8px",
      },
      ".cm-tooltip-autocomplete > ul > li": { padding: "6px 10px", fontSize: "14px" },
      ".cm-tooltip-autocomplete ul li[aria-selected]": {
        backgroundColor: p.selection,
        color: p.panelText,
      },
    },
    { dark }
  );

  const highlight = HighlightStyle.define([
    { tag: [t.keyword, t.modifier, t.controlKeyword, t.operatorKeyword], color: p.keyword },
    { tag: [t.string, t.special(t.string), t.regexp], color: p.string },
    { tag: [t.comment, t.lineComment, t.blockComment, t.docComment], color: p.comment, fontStyle: "italic" },
    { tag: [t.number, t.bool, t.null, t.atom], color: p.number },
    { tag: [t.function(t.variableName), t.function(t.propertyName), t.macroName], color: p.function },
    { tag: [t.typeName, t.className, t.namespace], color: p.type },
    { tag: [t.propertyName, t.attributeName, t.definition(t.variableName)], color: p.property },
    { tag: [t.operator, t.punctuation, t.separator], color: p.operator },
    { tag: [t.tagName], color: p.property },
    { tag: [t.heading], color: p.keyword, fontWeight: "bold" },
    { tag: [t.strong], fontWeight: "bold" },
    { tag: [t.emphasis], fontStyle: "italic" },
    { tag: [t.link, t.url], color: p.accent, textDecoration: "underline" },
    { tag: [t.invalid], color: "#ff5555" },
  ]);

  return [chrome, syntaxHighlighting(highlight)];
}

function snippetSource(languageName) {
  const entries = globals.snippets.filter(
    (s) => !s.language || s.language === "*" || s.language === languageName
  );
  if (entries.length === 0) return null;
  const options = entries.map((s) =>
    snippetCompletion(s.body, {
      label: s.prefix,
      detail: s.label || "snippet",
      type: "text",
      boost: 99,
    })
  );
  return (context) => {
    const word = context.matchBefore(/[\w$@.-]+/);
    if (!word && !context.explicit) return null;
    return { from: word ? word.from : context.pos, options, validFor: /^[\w$@.-]*$/ };
  };
}

function buildExtensions(languageName) {
  const extensions = [
    lineNumbers(),
    highlightActiveLineGutter(),
    highlightSpecialChars(),
    history(),
    foldGutter(),
    drawSelection(),
    dropCursor(),
    EditorState.allowMultipleSelections.of(true),
    indentOnInput(),
    bracketMatching(),
    closeBrackets(),
    autocompletion({ activateOnTyping: true, maxRenderedOptions: 40 }),
    highlightActiveLine(),
    highlightSelectionMatches(),
    EditorState.tabSize.of(globals.tabSize),
    indentUnit.of(" ".repeat(globals.tabSize)),
    EditorView.contentAttributes.of({
      autocapitalize: "off",
      autocorrect: "off",
      spellcheck: "false",
      autocomplete: "off",
    }),
    keymap.of([
      ...closeBracketsKeymap,
      ...defaultKeymap,
      ...searchKeymap,
      ...historyKeymap,
      ...foldKeymap,
      ...completionKeymap,
      indentWithTab,
      {
        key: "Mod-s",
        run: () => {
          notify("onSaveShortcut");
          return true;
        },
      },
    ]),
    buildTheme(),
    languageExtension(languageName),
    EditorState.languageData.of(() => [{ autocomplete: completeAnyWord }]),
    EditorView.updateListener.of(onUpdate),
  ];
  if (globals.wordWrap) extensions.push(EditorView.lineWrapping);
  const source = snippetSource(languageName);
  if (source) extensions.push(EditorState.languageData.of(() => [{ autocomplete: source }]));
  return extensions;
}

function onUpdate(update) {
  if (activeId === null) return;
  const doc = docs.get(activeId);
  if (!doc) return;
  if (update.docChanged) {
    const dirty = !update.state.doc.eq(doc.clean);
    if (dirty !== doc.dirty) {
      doc.dirty = dirty;
      notify("onDirty", activeId, dirty);
    }
  }
  if (update.selectionSet || update.docChanged) {
    const head = update.state.selection.main.head;
    const line = update.state.doc.lineAt(head);
    const selected = update.state.selection.main.to - update.state.selection.main.from;
    const key = line.number + ":" + (head - line.from) + ":" + selected;
    if (key !== lastCursorKey) {
      lastCursorKey = key;
      notify("onCursor", activeId, line.number, head - line.from + 1, selected);
    }
  }
}

function reportCursor() {
  if (!view || activeId === null) return;
  const sel = view.state.selection.main;
  const line = view.state.doc.lineAt(sel.head);
  lastCursorKey = line.number + ":" + (sel.head - line.from) + ":" + (sel.to - sel.from);
  notify("onCursor", activeId, line.number, sel.head - line.from + 1, sel.to - sel.from);
}

function saveActiveState() {
  if (activeId !== null && view) {
    const doc = docs.get(activeId);
    if (doc) doc.state = view.state;
  }
}

function openDoc(id, text, languageName) {
  saveActiveState();
  let doc = docs.get(id);
  if (!doc) {
    const state = EditorState.create({ doc: text, extensions: buildExtensions(languageName) });
    doc = { state, language: languageName, clean: state.doc, dirty: false };
    docs.set(id, doc);
  }
  activeId = id;
  view.setState(doc.state);
  reportCursor();
  view.focus();
}

function activate(id) {
  const doc = docs.get(id);
  if (!doc) return;
  saveActiveState();
  activeId = id;
  view.setState(doc.state);
  reportCursor();
  view.focus();
}

function closeDoc(id) {
  docs.delete(id);
  if (activeId === id) {
    activeId = null;
    view.setState(EditorState.create({ doc: "", extensions: buildExtensions("") }));
  }
}

function getText(id) {
  if (id === activeId && view) return view.state.doc.toString();
  const doc = docs.get(id);
  return doc ? doc.state.doc.toString() : null;
}

function markSaved(id) {
  const doc = docs.get(id);
  if (!doc) return;
  const current = id === activeId && view ? view.state : doc.state;
  doc.clean = current.doc;
  doc.dirty = false;
  notify("onDirty", id, false);
}

function reconfigureAll() {
  if (!view) return;
  saveActiveState();
  for (const [id, doc] of docs) {
    const effect = StateEffect.reconfigure.of(buildExtensions(doc.language));
    if (id === activeId) {
      view.dispatch({ effects: effect });
      doc.state = view.state;
    } else {
      doc.state = doc.state.update({ effects: effect }).state;
    }
  }
  const pal = currentPalette();
  const root = document.documentElement.style;
  root.setProperty("--bg", pal.background);
  root.setProperty("--fg", pal.foreground);
  root.setProperty("--gutter", pal.gutter);
}

function setConfig(json) {
  const cfg = JSON.parse(json);
  globals.dark = !!cfg.dark;
  globals.fontSize = cfg.fontSize || 14;
  globals.wordWrap = !!cfg.wordWrap;
  globals.tabSize = cfg.tabSize || 4;
  globals.palette = cfg.palette || null;
  globals.snippets = Array.isArray(cfg.snippets) ? cfg.snippets : [];
  reconfigureAll();
}

function insert(text) {
  if (!view) return;
  view.dispatch(view.state.replaceSelection(text), { scrollIntoView: true, userEvent: "input" });
  view.focus();
}

function gotoLine(line, column) {
  if (!view) return;
  const total = view.state.doc.lines;
  const number = Math.max(1, Math.min(total, line));
  const info = view.state.doc.line(number);
  const pos = Math.min(info.to, info.from + Math.max(0, (column || 1) - 1));
  view.dispatch({
    selection: { anchor: pos },
    effects: EditorView.scrollIntoView(pos, { y: "center" }),
  });
  view.focus();
}

function runCommand(name) {
  if (!view) return;
  switch (name) {
    case "undo":
      undo(view);
      break;
    case "redo":
      redo(view);
      break;
    case "find":
      openSearchPanel(view);
      break;
    case "indent":
      indentMore(view);
      break;
    case "outdent":
      indentLess(view);
      break;
    case "focus":
      view.focus();
      break;
  }
}

function diagnose() {
  const el = document.getElementById("diag");
  if (!el) return;
  const e = document.querySelector(".cm-editor");
  const c = document.querySelector(".cm-content");
  const g = document.querySelector(".cm-gutters");
  el.textContent =
    "cm " + (e ? e.offsetWidth + "x" + e.offsetHeight : "none") +
    " fg " + (c ? getComputedStyle(c).color : "-") +
    " gut " + (g ? getComputedStyle(g).backgroundColor : "-");
}

window.addEventListener("error", (event) => {
  const el = document.getElementById("diag");
  if (el) {
    el.style.color = "#ff6b6b";
    el.textContent = "JS error: " + event.message;
  }
});

function init() {
  view = new EditorView({
    state: EditorState.create({ doc: "", extensions: buildExtensions("") }),
    parent: document.getElementById("editor"),
  });
  window.Studio = {
    openDoc,
    activate,
    closeDoc,
    getText,
    markSaved,
    setConfig,
    insert,
    gotoLine,
    run: runCommand,
  };
  notify("onReady");
  setTimeout(diagnose, 1200);
  setInterval(diagnose, 5000);
}

init();
