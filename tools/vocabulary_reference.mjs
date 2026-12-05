// Each IDS operator gives the position of its children. A leaf is a visible component.
const positions = new Map([
  ["⿰", ["Trái", "Phải"]],
  ["⿱", ["Trên", "Dưới"]],
  ["⿲", ["Trái", "Giữa", "Phải"]],
  ["⿳", ["Trên", "Giữa", "Dưới"]],
  ["⿴", ["Khung bao kín", "Bên trong"]],
  ["⿵", ["Khung mở phía dưới", "Bên trong"]],
  ["⿶", ["Khung mở phía trên", "Bên trong"]],
  ["⿷", ["Khung mở bên phải", "Bên trong"]],
  ["⿸", ["Bao từ góc trên trái", "Bên trong"]],
  ["⿹", ["Bao từ góc trên phải", "Bên trong"]],
  ["⿺", ["Bao từ góc dưới trái", "Bên trong"]],
  ["⿻", ["Thành phần thứ nhất chồng nét", "Thành phần thứ hai"]],
  ["⿼", ["Khung mở bên trái", "Bên trong"]],
  ["⿽", ["Bao từ góc dưới phải", "Bên trong"]],
]);

const component = /^[\p{Script=Han}\u31C0-\u31EF]$/u;
const syllable = /^\p{Script=Latin}[\p{Script=Latin}\p{Mark}]*$/u;

function describeIds(ids, character) {
  const symbols = [...ids];
  let at = 0;
  const read = () => {
    const symbol = symbols[at++];
    const labels = positions.get(symbol);
    if (labels) {
      return labels.map((label) => {
        const part = read();
        return `${label} ${part.length === 1 ? part[0] : `(${part.join(" · ")})`}`;
      });
    }
    if (!symbol || !component.test(symbol) || symbol === character) {
      throw new Error(`Invalid IDS component for ${character}: ${ids}`);
    }
    return [symbol];
  };
  const parts = read();
  if (!positions.has(symbols[0]) || at !== symbols.length) {
    throw new Error(`Invalid IDS structure for ${character}: ${ids}`);
  }
  return parts;
}

export function vocabularyReference(lessons, source, readingOf, meaningOf) {
  const characters = {};
  const usedOverrides = new Set();
  const groups = lessons.map((lesson, index) => ({
    number: index + 1,
    words: lesson.vocabulary.map(([text, , meaning]) => {
      const letters = [...text];
      const parts = letters.map((letter) => {
        const entry = source.characters[letter];
        if (!entry || !syllable.test(entry.hanViet)) throw new Error(`Missing Hán Việt for ${letter} in ${text}`);
        if (!characters[letter]) {
          const radical = source.radicals[entry.radical];
          if (!radical || !radical.name || !component.test(radical.glyph)) {
            throw new Error(`Missing radical ${entry.radical} for ${letter}`);
          }
          const structure = Array.isArray(entry.structure)
            ? entry.structure
            : describeIds(entry.structure, letter);
          if (!structure.length || structure.some((part) => typeof part !== "string" || !part.trim())) {
            throw new Error(`Missing structure for ${letter}`);
          }
          const { mnemonic } = entry;
          if (typeof mnemonic !== "string" || !mnemonic.trim() || mnemonic !== mnemonic.trim()) {
            throw new Error(`Missing or invalid mnemonic for ${letter}`);
          }
          characters[letter] = { radical: radical.glyph, radicalName: radical.name, structure, mnemonic };
        }
        return entry.hanViet;
      });
      const override = source.wordReadings[text];
      if (override) usedOverrides.add(text);
      const hanViet = override ?? parts.join(" ");
      const sounds = hanViet.split(" ");
      if (sounds.length !== letters.length || !sounds.every((s) => syllable.test(s))) {
        throw new Error(`Invalid Hán Việt for ${text}: ${hanViet}`);
      }
      return { text, pinyin: readingOf(text), meaning: meaningOf(text, meaning), hanViet };
    }),
  }));
  for (const word of Object.keys(source.wordReadings)) {
    if (!usedOverrides.has(word)) throw new Error(`Unused Hán Việt override: ${word}`);
  }
  return { language: "zh-Hant-TW", meaningLanguage: "vi", lessons: groups, characters };
}
