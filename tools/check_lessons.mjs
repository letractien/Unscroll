// Checks the Traditional Chinese content against the lesson specs in tools/lessons (docs/CHINESE_CONTENT_RULES.md).
//
//   node tools/check_lessons.mjs                 report every lesson and fail on any problem
//   node tools/check_lessons.mjs --selftest      proves that each rule reports deliberately bad data
//   node tools/check_lessons.mjs --print <id>    prints the questions of a category in both languages, to be read
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

const root = join(dirname(fileURLToPath(import.meta.url)), "..");
const learning = join(root, "app", "src", "main", "assets", "learning");
const specs = join(root, "tools", "lessons");
const ZH = "zh-Hant-TW";
const HAN = /\p{Script=Han}/u;
const NUMERALS = "一二三四五六七八九十兩幾這那哪";

const readJson = (path) => JSON.parse(readFileSync(path, "utf8"));
const phrasesOf = (tag, category) => readJson(join(learning, "phrases", tag, `${category}.json`));
const hanOf = (text) => [...text].filter((ch) => HAN.test(ch));

export function load() {
  const shared = readJson(join(specs, "shared.json"));
  const lessons = readdirSync(specs)
    .filter((name) => /^bai_\d+\.json$/.test(name))
    .sort()
    .map((name) => ({ name: name.replace(".json", ""), ...readJson(join(specs, name)) }));
  const sentenceGroups = readJson(join(learning, "manifest.json")).categories.filter((c) => !c.kind);
  const categories = sentenceGroups.map((c) => c.id);
  const advancedGroups = new Set(sentenceGroups.filter((c) => c.advanced).map((c) => c.id));
  const content = Object.fromEntries(
    categories.map((id) => [
      id,
      phrasesOf(ZH, id).map((p) => ({
        id: p.id,
        text: p.text[ZH],
        lead: p.leadIn?.[ZH] ?? "",
        distractors: p.distractors?.[ZH] ?? [],
        blanks: p.cloze?.[ZH] ?? [],
      })),
    ]),
  );
  return { shared, lessons, categories, advancedGroups, content };
}

/** The measure word standing before each known noun of [text], as [measure, noun] pairs. */
function measurePairs(text, table) {
  const nouns = Object.keys(table).sort((a, b) => b.length - a.length).join("|");
  const measures = new Set(Object.values(table).flat());
  const pattern = new RegExp(`[${NUMERALS}]([${[...measures].join("")}])(?:中文|新|高的)?(${nouns})`, "gu");
  return [...text.matchAll(pattern)].map((m) => [m[1], m[2]]);
}

export function check({ shared, lessons, categories, advancedGroups = new Set(), content }) {
  const problems = [];
  const report = (lesson, rule, message) => problems.push({ lesson: lesson?.name ?? "-", rule, message });

  for (const id of categories) {
    const owners = lessons.filter((l) => l.categories.includes(id) || l.advancedCategory === id);
    if (owners.length !== 1) report(owners[0], "mapping", `category ${id} belongs to ${owners.length} lessons, wanted 1`);
  }

  const known = new Set(Object.keys(shared.functionWords).flatMap((words) => hanOf(words)));
  let foundationCount = 0;
  let advancedCount = 0;
  for (const lesson of lessons) {
    [...lesson.vocabulary, ...(lesson.supplementalVocabulary ?? [])].forEach(([word]) => hanOf(word).forEach((ch) => known.add(ch)));
    (lesson.supportVocabulary ?? []).forEach((word) => hanOf(word).forEach((ch) => known.add(ch)));
    const foundation = lesson.categories.flatMap((id) => content[id] ?? []);
    const advanced = content[lesson.advancedCategory] ?? [];
    foundationCount += foundation.length;
    advancedCount += advanced.length;
    const items = [...foundation, ...advanced];
    const byId = new Map(items.map((p) => [p.id, p]));
    for (const p of items) {
      if (!p.lead.trim()) report(lesson, "context", `${p.id} has no partner turn`);
    }
    for (const [id, pages] of Object.entries(lesson.pdfExamples ?? {})) {
      const citesPages = typeof pages === "string" && /^[1-9]\d*(?:–[1-9]\d*)?(?:, [1-9]\d*(?:–[1-9]\d*)?)*$/u.test(pages);
      if (!byId.has(id) || !citesPages) report(lesson, "source", `${id} has an invalid PDF reference (${pages})`);
    }

    // Size: one to two weeks of study.
    const { min, max } = shared.lessonSize;
    if (foundation.length < min || foundation.length > max) report(lesson, "size", `${foundation.length} foundation sentences, wanted ${min}-${max}`);
    const groups = lesson.categories.length;
    const { min: minGroups, max: maxGroups } = shared.lessonGroups;
    if (groups < minGroups || groups > maxGroups) report(lesson, "size", `${groups} groups, wanted ${minGroups}-${maxGroups}`);
    for (const id of lesson.categories) {
      if (advancedGroups.has(id)) report(lesson, "mapping", `foundation group ${id} marked advanced`);
      const count = content[id]?.length ?? 0;
      if (count < shared.categorySize.min || count > shared.categorySize.max) {
        report(lesson, "size", `category ${id} has ${count} sentences, wanted ${shared.categorySize.min}-${shared.categorySize.max}`);
      }
    }
    if (shared.advancedGroupSize) {
      const { min, max } = shared.advancedGroupSize;
      if (!advancedGroups.has(lesson.advancedCategory) || advanced.length < min || advanced.length > max) {
        report(lesson, "advanced", `expected an advanced conversation group with ${min}-${max} sentences`);
      }
      for (const { id } of advanced) {
        if (!(id in (lesson.pdfExamples ?? {}))) report(lesson, "source", `${id} has no PDF reference`);
      }
    }

    // Vocabulary: every word of the PDF is studied and comes back, and nothing unknown slips in.
    // A word learned only by its card (see the word cards in docs/CHINESE_CONTENT_RULES.md) need not be in a sentence.
    const excluded = new Set([...(lesson.excludedVocabulary ?? []).map((e) => e.word), ...(lesson.cardOnlyVocabulary ?? [])]);
    for (const [word] of [...lesson.vocabulary, ...(lesson.supplementalVocabulary ?? [])]) {
      if (excluded.has(word)) continue;
      const answers = items.filter((p) => p.text.includes(word)).length;
      const sentences = items.filter((p) => p.text.includes(word) || p.lead.includes(word)).length;
      if (answers === 0) report(lesson, "word-missing", `${word} is in no sentence to learn`);
      else if (sentences < shared.wordMinSentences) report(lesson, "word-once", `${word} appears in only ${sentences} sentence`);
    }
    const unknown = new Map();
    for (const p of items) {
      for (const text of [p.text, p.lead, ...p.distractors, ...p.blanks]) {
        for (const ch of hanOf(text)) {
          if (!known.has(ch) && !unknown.has(ch)) unknown.set(ch, p.id);
        }
      }
    }
    if (unknown.size) {
      report(lesson, "unknown-word", `${unknown.size} characters not taught yet: ${[...unknown].map(([ch, id]) => `${ch}(${id})`).join(" ")}`);
    }

    // Grammar: every point of the PDF is practised, and nothing from a later lesson appears.
    for (const point of lesson.grammar) {
      const pattern = new RegExp(point.pattern, "u");
      const count = items.filter((p) => pattern.test(p.text)).length;
      if (count < shared.grammarMinItems) report(lesson, "grammar", `${point.name}: ${count} sentences, wanted ${shared.grammarMinItems}`);
    }
    const taught = new Set(lessons.slice(0, lessons.indexOf(lesson) + 1).flatMap((l) => l.teaches ?? []));
    for (const later of shared.laterStructures.filter((s) => !taught.has(s.id))) {
      const pattern = new RegExp(later.pattern, "u");
      const hits = items.filter((p) => pattern.test(p.text)).map((p) => p.id);
      if (hits.length) report(lesson, "later-structure", `${later.id} is not taught yet: ${hits.join(" ")}`);
      const leads = items.filter((p) => pattern.test(p.lead)).map((p) => p.id);
      if (leads.length) report(lesson, "later-structure", `${later.id} is not taught yet in the cues: ${leads.join(" ")}`);
    }
    for (const p of items) {
      const own = measurePairs(p.text, shared.measureWords);
      for (const [measure, noun] of own) {
        if (!shared.measureWords[noun].includes(measure)) report(lesson, "measure-word", `${p.id}: ${measure} does not count ${noun}`);
      }
      // A wrong option must not swap in another measure word that is also right.
      for (const wrong of p.distractors) {
        for (const [measure, noun] of measurePairs(wrong, shared.measureWords)) {
          const answer = own.find(([, n]) => n === noun);
          if (answer && answer[0] !== measure && shared.measureWords[noun].includes(measure)) {
            report(lesson, "measure-word", `${p.id}: wrong option '${wrong}' uses ${measure}, which also counts ${noun}`);
          }
        }
      }
    }

    // Situations: every situation of the PDF is practised and every sentence belongs to one.
    const placed = new Set();
    for (const situation of lesson.situations) {
      const here = situation.items.filter((id) => byId.has(id));
      here.forEach((id) => placed.add(id));
      const gone = situation.items.filter((id) => !byId.has(id));
      if (gone.length) report(lesson, "situation", `${situation.id} names sentences that are not in this lesson: ${gone.join(" ")}`);
      if (here.length < shared.situationMinItems) report(lesson, "situation", `${situation.name}: ${here.length} sentences, wanted ${shared.situationMinItems}`);
    }
    const loose = [...byId.keys()].filter((id) => !placed.has(id));
    if (loose.length) report(lesson, "situation", `sentences without a situation: ${loose.join(" ")}`);
  }
  if (shared.advancedRatio !== undefined && advancedCount !== Math.round(foundationCount * shared.advancedRatio)) {
    report(null, "advanced", `${advancedCount} advanced sentences for ${foundationCount} foundation sentences, wanted ${shared.advancedRatio * 100}%`);
  }
  return problems;
}

/** Prints the report and returns false on any problem. */
export function run() {
  const data = load();
  const problems = check(data);
  for (const lesson of data.lessons) {
    const own = problems.filter((p) => p.lesson === lesson.name);
    const count = lesson.categories.reduce((sum, id) => sum + (data.content[id]?.length ?? 0), 0);
    const advancedCount = data.content[lesson.advancedCategory]?.length ?? 0;
    console.log(`${lesson.name}: ${count} foundation + ${advancedCount} advanced sentences, ${own.length} problems`);
    own.forEach((p) => console.log(`  [${p.rule}] ${p.message}`));
  }
  problems.filter((p) => p.lesson === "-").forEach((p) => console.log(`[${p.rule}] ${p.message}`));
  return problems.length === 0;
}

function selftest() {
  const shared = {
    lessonSize: { min: 1, max: 3 },
    lessonGroups: { min: 1, max: 1 },
    categorySize: { min: 1, max: 2 },
    grammarMinItems: 1,
    situationMinItems: 1,
    wordMinSentences: 1,
    functionWords: { "我": "" },
    measureWords: { "書": ["本"], "羊": ["頭", "隻"] },
    laterStructures: [{ id: "le", pattern: "了" }],
  };
  const lesson = {
    name: "bai_01",
    categories: ["a"],
    vocabulary: [["有"], ["一"], ["本"], ["書"], ["頭"], ["隻"], ["羊"]],
    grammar: [{ name: "have", pattern: "有" }],
    situations: [{ id: "s", name: "s", items: ["x_1"] }],
  };
  const item = (id, text, distractors = []) => ({ id, text, lead: "我有書。", distractors, blanks: [] });
  const good = [item("x_1", "我有一本書。")];
  const rules = (items, change = {}) =>
    new Set(check({ shared, lessons: [{ ...lesson, ...change }], categories: ["a"], content: { a: items } }).map((p) => p.rule));

  const cases = [
    ["unknown-word", rules([item("x_1", "我有一本詞。")])],
    ["later-structure", rules([item("x_1", "我有一本書了。")])],
    ["later-structure", rules([{ ...good[0], lead: "我有書了。" }])],
    ["word-missing", rules(good, { vocabulary: [...lesson.vocabulary, ["貓"]] })],
    ["size", rules([...good, item("x_2", "我有書。"), item("x_3", "我有本書。")])],
    ["grammar", rules(good, { grammar: [{ name: "no", pattern: "沒" }] })],
    ["situation", rules([...good, item("x_2", "我有書。")])],
    ["measure-word", rules([item("x_1", "我有一頭書。")])],
    ["measure-word", rules([item("x_1", "我有一頭羊。", ["我有一隻羊。"])], { vocabulary: lesson.vocabulary })],
    ["mapping", rules(good, { categories: [] })],
    ["context", rules([{ ...good[0], lead: " " }])],
    ["source", rules(good, { pdfExamples: { x_2: "4–5" } })],
    ["source", rules(good, { pdfExamples: { x_1: "0" } })],
  ];
  const quiet = [...rules(good)].filter((rule) => rule !== "word-missing");
  const failed = cases.filter(([rule, found]) => !found.has(rule)).map(([rule]) => rule);
  if (failed.length || quiet.length) {
    console.log(`selftest FAILED: not reported ${failed.join(" ")}; reported on good data ${quiet.join(" ")}`);
    return false;
  }
  console.log(`selftest passed: ${cases.length} bad cases reported`);
  return true;
}

function print(category) {
  const zh = phrasesOf(ZH, category);
  const en = phrasesOf("en-US", category);
  zh.forEach((p, i) => {
    for (const [tag, q] of [[ZH, p], ["en-US", en[i]]]) {
      const blank = q.cloze?.[tag]?.[0];
      const reply = blank ? q.text[tag].replace(blank, `[${blank}]`) : q.text[tag];
      console.log(`${p.id} ${q.leadIn[tag]} > ${reply}`);
      console.log(`    ${(q.distractors?.[tag] ?? []).join(" / ")}`);
    }
    console.log(`    ${p.reading[ZH]} | ${p.text.vi} | ${p.leadIn.vi} | ${p.note.vi}`);
  });
}

if (process.argv[1] && existsSync(process.argv[1]) && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [mode, argument] = process.argv.slice(2);
  if (mode === "--print") print(argument);
  else if (mode === "--selftest") process.exitCode = selftest() ? 0 : 1;
  else process.exitCode = run() ? 0 : 1;
}
