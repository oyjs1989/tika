#!/usr/bin/env node
// Validate Tika question-bank files.
//
// Mirrors app/src/main/java/com/tika/app/parser/QuestionParser.kt (v1.0.4)
// for the canonical JSON / CSV fields, and adds a few quality warnings that do
// not make the app's importer reject the file.
//
// Usage: node validate-cards.mjs <file.json|file.csv> [more files...]
// Exit:  0 = no [error], 1 = at least one [error] or unreadable file.

import { createHash } from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';

const MAX_FILE_BYTES = 20 * 1024 * 1024;
const MAX_IMPORT_OPTIONS = 26;
const MAX_PRINTED_ISSUES = 50;
const TYPE_VALUES = ['single', 'multiple', 'true_false', 'fill', 'flashcard'];
const TYPE_LABELS = {
  single: '单选',
  multiple: '多选',
  true_false: '判断',
  fill: '填空',
  flashcard: '记忆卡',
};

const TYPE_ALIASES = new Map(
  Object.entries({
    single: 'single',
    single_choice: 'single',
    choice: 'single',
    radio: 'single',
    单选: 'single',
    单选题: 'single',
    multiple: 'multiple',
    multiple_choice: 'multiple',
    multi: 'multiple',
    checkbox: 'multiple',
    多选: 'multiple',
    多选题: 'multiple',
    true_false: 'true_false',
    truefalse: 'true_false',
    judge: 'true_false',
    judgment: 'true_false',
    tf: 'true_false',
    boolean: 'true_false',
    判断: 'true_false',
    判断题: 'true_false',
    fill: 'fill',
    fill_blank: 'fill',
    blank: 'fill',
    cloze: 'fill',
    填空: 'fill',
    填空题: 'fill',
    flashcard: 'flashcard',
    basic: 'flashcard',
    card: 'flashcard',
    qa: 'flashcard',
    记忆卡: 'flashcard',
    问答: 'flashcard',
    背诵: 'flashcard',
  })
);

const ANSWER_DELIMITERS = /[|｜,，;；、\s]+/;
const TAG_DELIMITERS = /[|｜,，;；]/;
const OPTION_LABEL_RE = /^\s*(?:[（(]([A-Ha-h])[）)]|([A-Ha-h])\s*[.、．:：])\s*/;
const BARE_OPTION_RE = /^\s*([A-H])\s+(?=\S)/;
const TRUE_ANSWER_WORDS = new Set([
  'true', 't', '1', '对', '正确', '是', '√', 'yes', 'y', 'a',
]);
const FALSE_ANSWER_WORDS = new Set([
  'false', 'f', '0', '错', '错误', '否', '×', 'x', 'no', 'n', 'b',
]);
const LOOKS_TRUE_FALSE_WORDS = new Set([
  'true', 'false', 't', 'f', '对', '错', '正确', '错误', '是', '否', '√', '×', 'yes', 'no',
]);

function asString(value) {
  if (value === null || value === undefined) return '';
  return typeof value === 'string' ? value.trim() : String(value).trim();
}

function isPlainObject(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function hasOwn(obj, key) {
  return Object.prototype.hasOwnProperty.call(obj, key);
}

function firstNonBlank(...values) {
  for (const value of values) {
    const text = asString(value);
    if (text !== '') return text;
  }
  return '';
}

function firstArray(obj, ...keys) {
  for (const key of keys) {
    if (Array.isArray(obj[key])) return obj[key];
  }
  return null;
}

function stringField(obj, key) {
  if (!hasOwn(obj, key) || obj[key] === null || obj[key] === undefined) return '';
  return asString(obj[key]);
}

function jsonAnswer(obj) {
  for (const key of ['answer', 'answers', 'correct']) {
    if (hasOwn(obj, key) && obj[key] !== null && obj[key] !== undefined) return obj[key];
  }
  return null;
}

function parseType(raw) {
  const key = asString(raw).toLowerCase();
  if (key === '') return null;
  return TYPE_ALIASES.get(key) ?? null;
}

function isChoiceType(type) {
  return type === 'single' || type === 'multiple' || type === 'true_false';
}

function optionLetter(index) {
  return index >= 0 && index < 26 ? String.fromCharCode('A'.charCodeAt(0) + index) : String(index + 1);
}

function normalizeForMatch(raw) {
  return asString(raw).toLowerCase().replace(/\s+/g, ' ');
}

function normalizeHeader(raw) {
  return asString(raw).replace(/^\uFEFF/, '').toLowerCase().replace(/[\s_-]+/g, '');
}

function optionColumnIndex(raw) {
  const header = normalizeHeader(raw);
  const patterns = [
    /^option([a-h])$/,
    /^选项([a-h])$/,
    /^([a-h])选项$/,
    /^([a-h])$/,
  ];
  for (const pattern of patterns) {
    const match = header.match(pattern);
    if (match) {
      return match[1].toUpperCase().charCodeAt(0) - 'A'.charCodeAt(0);
    }
  }
  return null;
}

function stripOptionLabel(raw) {
  const trimmed = asString(raw);
  const stripped = trimmed.replace(OPTION_LABEL_RE, '');
  if (stripped !== trimmed) return stripped.trim();
  const bare = trimmed.replace(BARE_OPTION_RE, '');
  return bare !== trimmed ? bare.trim() : trimmed;
}

function splitTags(raw) {
  const tags = [];
  for (const part of asString(raw).split(TAG_DELIMITERS)) {
    const tag = part.trim().replace(/^#/, '').trim();
    if (tag !== '' && !tags.includes(tag)) tags.push(tag);
  }
  return tags;
}

function parseJsonTags(obj) {
  if (!hasOwn(obj, 'tags') || obj.tags === null || obj.tags === undefined) return [];
  if (Array.isArray(obj.tags)) {
    const tags = [];
    for (const value of obj.tags) {
      const tag = asString(value).replace(/^#/, '').trim();
      if (tag !== '' && !tags.includes(tag)) tags.push(tag);
    }
    return tags;
  }
  if (typeof obj.tags === 'string') return splitTags(obj.tags);
  return [];
}

function parseJsonOptions(obj) {
  const array = firstArray(obj, 'options', 'choices');
  if (array) {
    return array.map(asString).filter((text) => text !== '');
  }

  const map = isPlainObject(obj.options)
    ? obj.options
    : isPlainObject(obj.choices)
      ? obj.choices
      : null;
  if (map) {
    const keys = Object.keys(map).sort((a, b) => {
      const left = a.toLowerCase();
      const right = b.toLowerCase();
      return left < right ? -1 : left > right ? 1 : 0;
    });
    return keys.map((key) => asString(map[key])).filter((text) => text !== '');
  }

  const pairs = [];
  for (const key of Object.keys(obj)) {
    const index = optionColumnIndex(key);
    if (index !== null) pairs.push([index, key]);
  }
  if (pairs.length > 0) {
    pairs.sort((left, right) => left[0] - right[0]);
    const result = [];
    let expected = 0;
    for (const [index, key] of pairs) {
      if (index !== expected) {
        throw new Error('选项列应连续排列（optionA、optionB…）');
      }
      const text = asString(obj[key]);
      if (text !== '') result.push(text);
      expected += 1;
    }
    return result;
  }

  return [];
}

function parseTrueFalse(raw) {
  if (typeof raw === 'boolean') return raw;
  if (typeof raw === 'number') {
    const value = Math.trunc(raw);
    if (value === 1) return true;
    if (value === 0) return false;
    throw new Error('判断题答案应为 true/false 或 1/0');
  }
  if (Array.isArray(raw)) {
    if (raw.length !== 1) throw new Error('判断题只能有一个答案');
    return parseTrueFalse(raw[0]);
  }
  if (typeof raw === 'string') {
    const value = raw.trim().toLowerCase();
    if (TRUE_ANSWER_WORDS.has(value)) return true;
    if (FALSE_ANSWER_WORDS.has(value)) return false;
    throw new Error('判断题答案应使用 true/false、对/错 或 A/B（A=正确，B=错误）');
  }
  throw new Error('判断题答案格式不正确');
}

function answerAsText(raw) {
  if (raw === null || raw === undefined) return '';
  if (typeof raw === 'string') return raw.trim();
  if (Array.isArray(raw)) {
    return raw
      .map((value) => (value === null || value === undefined ? '' : String(value).trim()))
      .filter((value) => value !== '')
      .join('|');
  }
  return String(raw).trim();
}

function looksMultipleChoiceAnswer(raw, options) {
  if (Array.isArray(raw)) return raw.length > 1;
  if (typeof raw !== 'string') return false;
  const clean = raw.trim();
  if (clean === '') return false;
  if (
    options.some(
      (option) =>
        normalizeForMatch(option) === normalizeForMatch(clean) ||
        normalizeForMatch(option) === normalizeForMatch(stripOptionLabel(clean))
    )
  ) {
    return false;
  }
  const parts = clean.split(ANSWER_DELIMITERS).filter((part) => part.trim() !== '');
  if (parts.length > 1) return true;
  return (
    clean.length > 1 &&
    [...clean].every((char) => {
      const upper = char.toUpperCase();
      return upper >= 'A' && upper <= 'Z';
    })
  );
}

function looksTrueFalseAnswer(raw) {
  return LOOKS_TRUE_FALSE_WORDS.has(asString(raw).toLowerCase());
}

function parseChoiceIndexes(raw, options, type) {
  if (raw === null || raw === undefined) throw new Error('缺少答案');

  const resolveToken = (token) => {
    const clean = String(token).trim();
    if (clean === '') return [];
    const exact = options.findIndex(
      (option) =>
        normalizeForMatch(option) === normalizeForMatch(clean) ||
        normalizeForMatch(option) === normalizeForMatch(stripOptionLabel(clean))
    );
    if (exact >= 0) return [exact];

    if (
      type === 'multiple' &&
      clean.length > 1 &&
      [...clean].every((char) => {
        const upper = char.toUpperCase();
        return upper >= 'A' && upper <= 'Z';
      })
    ) {
      return [...clean].map((char) => char.toUpperCase().charCodeAt(0) - 'A'.charCodeAt(0));
    }

    if (clean.length === 1) {
      const letter = clean.toUpperCase();
      if (letter >= 'A' && letter <= 'Z') {
        return [letter.charCodeAt(0) - 'A'.charCodeAt(0)];
      }
    }

    if (/^[+-]?\d+$/.test(clean)) {
      const number = Number(clean);
      return [number === 0 ? 0 : number - 1];
    }

    throw new Error(`无法识别答案「${token}」，请使用字母 A/B/C 或选项原文`);
  };

  let tokens = [];
  if (Array.isArray(raw)) {
    for (let index = 0; index < raw.length; index += 1) {
      const item = raw[index];
      if (typeof item === 'string' || typeof item === 'number' || typeof item === 'boolean') {
        tokens.push(String(item).trim());
      } else {
        throw new Error(`答案数组中的第 ${index + 1} 项格式不正确`);
      }
    }
  } else if (typeof raw === 'string') {
    const clean = raw.trim();
    if (clean === '') throw new Error('缺少答案');
    const exact = options.findIndex(
      (option) => normalizeForMatch(option) === normalizeForMatch(clean)
    );
    if (exact >= 0) return [exact];
    tokens = clean.split(ANSWER_DELIMITERS).filter((token) => token.trim() !== '');
  } else if (typeof raw === 'number' || typeof raw === 'boolean') {
    tokens = [String(raw)];
  } else {
    throw new Error('答案格式不正确');
  }

  if (tokens.length === 0) throw new Error('缺少答案');
  const result = new Set();
  for (const token of tokens) {
    const resolved = resolveToken(token);
    for (const index of resolved) {
      if (index < 0 || index >= options.length) {
        throw new Error(`答案「${token}」超出选项范围（共 ${options.length} 个选项）`);
      }
      result.add(index);
    }
  }
  if (result.size === 0) throw new Error('缺少答案');
  if (type === 'single' && result.size > 1) {
    const letters = [...result]
      .sort((left, right) => left - right)
      .map(optionLetter)
      .join('、');
    throw new Error(`单选题只能有一个答案，当前为 ${letters}`);
  }
  return [...result].sort((left, right) => left - right);
}

function qualityWarnings(question) {
  const warnings = [];

  if (question.options.length > 1) {
    const seen = new Set();
    for (const option of question.options) {
      const key = normalizeForMatch(option);
      if (seen.has(key)) {
        warnings.push(`选项文本重复：「${option}」`);
        break;
      }
      seen.add(key);
    }
  }

  if (!question.explanation) {
    warnings.push('未写 explanation，建议补充解析');
  }

  if (question.type === 'multiple' && question.correct.length < 2) {
    warnings.push('多选题只有 1 个正确答案，建议至少 2 个');
  }

  if (
    question.type === 'fill' &&
    /(\*\*|==|<\/?(?:b|strong|mark)>)/i.test(question.answerText)
  ) {
    warnings.push('填空题答案含重点标记语法；重点标记只用于显示，不参与判题');
  }

  return warnings;
}

function buildQuestionId(question) {
  const stem = question.stem.trim().replace(/\s+/g, ' ');
  const options = question.options
    .map((option) => option.trim().replace(/\s+/g, ' '))
    .join('\u001F');
  const answerPart = isChoiceType(question.type)
    ? [...new Set(question.correct)].sort((left, right) => left - right).join(',')
    : question.answerText.trim().toLowerCase();
  const identity = [question.deck.trim(), question.type, stem, options, answerPart].join('\u001E');
  return createHash('sha256').update(identity, 'utf8').digest('hex').slice(0, 24);
}

function parseJsonQuestion(obj, fallbackDeck) {
  const warnings = [];

  const frontField = stringField(obj, 'front');
  const backField = firstNonBlank(
    stringField(obj, 'back'),
    stringField(obj, 'answerText'),
    stringField(obj, 'backText')
  );
  const stem = firstNonBlank(
    stringField(obj, 'question'),
    stringField(obj, 'stem'),
    frontField,
    stringField(obj, 'text'),
    stringField(obj, 'title')
  );
  if (stem === '') throw new Error('缺少题目内容（question / stem / front）');

  const deck = stringField(obj, 'deck') || asString(fallbackDeck) || '导入题库';
  const explanation = firstNonBlank(
    stringField(obj, 'explanation'),
    stringField(obj, 'analysis'),
    stringField(obj, 'rationale')
  );
  const tags = parseJsonTags(obj);
  const rawAnswer = jsonAnswer(obj);
  const options = parseJsonOptions(obj)
    .map(stripOptionLabel)
    .filter((option) => option !== '');
  const typeField = stringField(obj, 'type');
  const explicitType = typeField === '' ? null : parseType(typeField);
  if (typeField !== '' && explicitType === null) {
    throw new Error(`不支持的题型「${typeField}」`);
  }

  let type = explicitType;
  if (type === null) {
    if (typeof rawAnswer === 'boolean') {
      type = 'true_false';
    } else if (options.length > 0) {
      type = looksMultipleChoiceAnswer(rawAnswer, options) ? 'multiple' : 'single';
    } else if (frontField !== '' || (rawAnswer === null && backField !== '')) {
      type = 'flashcard';
    } else {
      type = 'fill';
    }
    warnings.push(`未写 type，按「${TYPE_LABELS[type]}」推断；生成时请显式写 type`);
  }

  if (type !== 'single' && type !== 'multiple' && options.length > 0) {
    warnings.push(`${TYPE_LABELS[type]}不需要 options，已忽略`);
  }

  let correct = [];
  let answerText = '';
  let finalOptions = [];

  if (type === 'true_false') {
    if (rawAnswer === null) throw new Error('判断题缺少 answer');
    correct = [parseTrueFalse(rawAnswer) ? 0 : 1];
  } else if (type === 'single' || type === 'multiple') {
    if (options.length < 2) throw new Error('选择题至少需要 2 个选项');
    if (options.length > MAX_IMPORT_OPTIONS) throw new Error('选择题最多支持 26 个选项');
    if (rawAnswer === null) throw new Error('选择题缺少 answer');
    correct = parseChoiceIndexes(rawAnswer, options, type);
    if (type === 'single' && correct.length !== 1) throw new Error('单选题只能有一个答案');
    finalOptions = options;
  } else if (type === 'fill') {
    answerText = firstNonBlank(answerAsText(rawAnswer), backField);
    if (answerText === '') throw new Error('填空题缺少答案');
  } else if (type === 'flashcard') {
    answerText = firstNonBlank(backField, answerAsText(rawAnswer));
    if (answerText === '') throw new Error('记忆卡缺少背面内容（back / answer）');
  } else {
    throw new Error('不支持的题型');
  }

  const question = {
    type,
    deck,
    stem,
    options: finalOptions,
    correct,
    answerText,
    explanation,
    tags,
  };
  question.id = buildQuestionId(question);
  warnings.push(...qualityWarnings(question));
  return { question, warnings };
}

function parseJson(text, defaultDeck) {
  const questions = [];
  const errors = [];
  const warnings = [];
  const items = [];

  let root;
  try {
    root = JSON.parse(text);
  } catch (error) {
    return { questions, errors: [`JSON 解析失败：${error.message}`], warnings };
  }

  if (Array.isArray(root)) {
    for (let index = 0; index < root.length; index += 1) {
      const obj = root[index];
      if (!isPlainObject(obj)) {
        errors.push(`第 ${index + 1} 项不是题目对象`);
      } else {
        items.push({ obj, fallbackDeck: defaultDeck, label: `第 ${index + 1} 项` });
      }
    }
  } else if (isPlainObject(root)) {
    if (Array.isArray(root.decks)) {
      for (let deckIndex = 0; deckIndex < root.decks.length; deckIndex += 1) {
        const deckObj = root.decks[deckIndex];
        if (!isPlainObject(deckObj)) {
          errors.push(`decks 第 ${deckIndex + 1} 项不是对象`);
          continue;
        }
        const deckName =
          firstNonBlank(
            stringField(deckObj, 'name'),
            stringField(deckObj, 'deck'),
            stringField(deckObj, 'title')
          ) || `牌组 ${deckIndex + 1}`;
        const deckQuestions = firstArray(deckObj, 'questions', 'cards', 'items');
        if (deckQuestions === null) {
          errors.push(`牌组「${deckName}」缺少 questions 数组`);
          continue;
        }
        for (let index = 0; index < deckQuestions.length; index += 1) {
          const obj = deckQuestions[index];
          if (!isPlainObject(obj)) {
            errors.push(`牌组「${deckName}」第 ${index + 1} 题不是对象`);
          } else {
            items.push({
              obj,
              fallbackDeck: deckName,
              label: `牌组「${deckName}」第 ${index + 1} 题`,
            });
          }
        }
      }
    } else {
      const rootQuestions = firstArray(root, 'questions', 'cards', 'items');
      if (rootQuestions !== null) {
        for (let index = 0; index < rootQuestions.length; index += 1) {
          const obj = rootQuestions[index];
          if (!isPlainObject(obj)) {
            errors.push(`第 ${index + 1} 项不是题目对象`);
          } else {
            items.push({ obj, fallbackDeck: defaultDeck, label: `第 ${index + 1} 项` });
          }
        }
      } else if (hasOwn(root, 'question') || hasOwn(root, 'front') || hasOwn(root, 'stem')) {
        items.push({ obj: root, fallbackDeck: defaultDeck, label: '第 1 题' });
      } else {
        errors.push('JSON 中缺少 questions / cards / items / decks 数组');
      }
    }
  } else {
    errors.push('JSON 顶层应为对象或数组');
  }

  const ids = new Set();
  for (const item of items) {
    try {
      const parsed = parseJsonQuestion(item.obj, item.fallbackDeck);
      if (ids.has(parsed.question.id)) {
        errors.push(`${item.label}：与前面的题目重复，已跳过`);
      } else {
        ids.add(parsed.question.id);
        questions.push(parsed.question);
        for (const warning of parsed.warnings) {
          warnings.push(`${item.label}：${warning}`);
        }
      }
    } catch (error) {
      errors.push(`${item.label}：${error.message || '格式不正确'}`);
    }
  }

  if (questions.length === 0 && errors.length === 0) {
    errors.push('没有识别到题目，请检查字段名称');
  }
  return { questions, errors, warnings };
}

function detectDelimiter(text) {
  const counts = { ',': 0, '\t': 0, ';': 0 };
  let inQuotes = false;
  let index = 0;
  while (index < text.length) {
    const char = text[index];
    if (char === '"') {
      if (inQuotes && index + 1 < text.length && text[index + 1] === '"') {
        index += 1;
      } else {
        inQuotes = !inQuotes;
      }
    } else if (!inQuotes && (char === '\n' || char === '\r')) {
      break;
    } else if (!inQuotes && hasOwn(counts, char)) {
      counts[char] += 1;
    }
    index += 1;
  }

  let best = ',';
  let bestCount = -1;
  for (const delimiter of [',', '\t', ';']) {
    if (counts[delimiter] > bestCount) {
      bestCount = counts[delimiter];
      best = delimiter;
    }
  }
  return best;
}

function parseCsvRows(text, delimiter) {
  const rows = [];
  let row = [];
  let field = '';
  let inQuotes = false;
  let index = 0;

  while (index < text.length) {
    const char = text[index];
    if (inQuotes) {
      if (char === '"') {
        if (index + 1 < text.length && text[index + 1] === '"') {
          field += '"';
          index += 1;
        } else {
          inQuotes = false;
        }
      } else {
        field += char;
      }
    } else if (char === '"') {
      if (field === '') {
        inQuotes = true;
      } else {
        field += char;
      }
    } else if (char === delimiter) {
      row.push(field);
      field = '';
    } else if (char === '\r') {
      if (index + 1 < text.length && text[index + 1] === '\n') index += 1;
      row.push(field);
      field = '';
      rows.push(row);
      row = [];
    } else if (char === '\n') {
      row.push(field);
      field = '';
      rows.push(row);
      row = [];
    } else {
      field += char;
    }
    index += 1;
  }

  if (inQuotes) throw new Error('引号未闭合');
  if (field !== '' || row.length > 0) {
    row.push(field);
    rows.push(row);
  }
  return rows;
}

function buildCsvLayout(headerRow) {
  let stem = null;
  let answer = null;
  let back = null;
  let deck = null;
  let type = null;
  let options = null;
  let explanation = null;
  let tags = null;
  let usesFront = false;
  const optionColumns = {};

  headerRow.forEach((rawHeader, column) => {
    const header = normalizeHeader(rawHeader);
    if (header === '') return;

    if (['deck', '牌组', '分组', '分类', '题库'].includes(header) && deck === null) {
      deck = column;
    } else if (['type', '题型', '类型'].includes(header) && type === null) {
      type = column;
    } else if (['question', 'stem', '题目', '问题', '题干'].includes(header) && stem === null) {
      stem = column;
    } else if (header === 'front' || header === '正面') {
      if (stem === null) stem = column;
      usesFront = true;
    } else if (['options', 'option', 'choices', '选项'].includes(header) && options === null) {
      options = column;
    } else if (
      ['answer', 'answers', 'correct', '答案', '正确答案'].includes(header) &&
      answer === null
    ) {
      answer = column;
    } else if (['back', '背面'].includes(header) && back === null) {
      back = column;
    } else if (
      ['explanation', 'analysis', 'rationale', '解析', '说明'].includes(header) &&
      explanation === null
    ) {
      explanation = column;
    } else if (['tags', 'tag', '标签'].includes(header) && tags === null) {
      tags = column;
    } else {
      const optionIndex = optionColumnIndex(header);
      if (optionIndex !== null && optionColumns[optionIndex] === undefined) {
        optionColumns[optionIndex] = column;
      }
    }
  });

  if (stem === null) {
    throw new Error('无法识别表头：缺少题目列（question / stem / front / 题目）');
  }
  if (answer === null && back === null) {
    throw new Error('无法识别表头：缺少答案列（answer / correct / back / 答案）');
  }

  return { stem, answer, back, deck, type, options, explanation, tags, usesFront, optionColumns };
}

function parseCsvRow(row, layout, defaultDeck) {
  const warnings = [];
  const cell = (index) => {
    if (index === null || index === undefined || index < 0 || index >= row.length) return '';
    return asString(row[index]);
  };

  const stem = cell(layout.stem);
  if (stem === '') throw new Error('缺少题目');

  const deck = cell(layout.deck) || asString(defaultDeck) || '导入题库';
  const answer = cell(layout.answer);
  const back = cell(layout.back);

  const optionColumnIndexes = Object.keys(layout.optionColumns).map(Number);
  let optionCells = [];
  if (optionColumnIndexes.length > 0) {
    const highest = Math.max(...optionColumnIndexes);
    const values = [];
    for (let index = 0; index <= highest; index += 1) {
      const column = layout.optionColumns[index];
      if (column === undefined) {
        throw new Error('选项列应连续排列（optionA、optionB…）');
      }
      values.push(cell(column));
    }
    let lastFilled = -1;
    values.forEach((value, index) => {
      if (value !== '') lastFilled = index;
    });
    if (lastFilled >= 0) {
      const trimmed = values.slice(0, lastFilled + 1);
      if (trimmed.some((value) => value === '')) throw new Error('选项列存在空缺');
      optionCells = trimmed;
    }
  }
  if (optionCells.length === 0) {
    optionCells = cell(layout.options)
      .split(/[|｜]/)
      .map((value) => value.trim())
      .filter((value) => value !== '');
  }

  const options = optionCells.map(stripOptionLabel);
  if (options.some((option) => option === '')) throw new Error('选项内容不能为空');

  const typeField = cell(layout.type);
  const explicitType = typeField === '' ? null : parseType(typeField);
  if (typeField !== '' && explicitType === null) {
    throw new Error(`不支持的题型「${typeField}」`);
  }
  if (explicitType === 'multiple' && options.length === 0) {
    throw new Error('多选题缺少选项');
  }

  let type = explicitType;
  if (type === null) {
    if (options.length > 0) {
      type = looksMultipleChoiceAnswer(answer, options) ? 'multiple' : 'single';
    } else if (layout.back !== null || layout.usesFront) {
      type = 'flashcard';
    } else if (looksTrueFalseAnswer(answer)) {
      type = 'true_false';
    } else {
      type = 'fill';
    }
    warnings.push(`未写 type，按「${TYPE_LABELS[type]}」推断；生成时请显式写 type`);
  }

  if (type !== 'single' && type !== 'multiple' && options.length > 0) {
    warnings.push(`${TYPE_LABELS[type]}不需要 options，已忽略`);
  }

  const explanation = cell(layout.explanation);
  const tags = splitTags(cell(layout.tags));

  let correct = [];
  let answerText = '';
  let finalOptions = [];

  if (type === 'true_false') {
    const raw = answer || back;
    if (raw === '') throw new Error('判断题缺少答案');
    correct = [parseTrueFalse(raw) ? 0 : 1];
  } else if (type === 'single' || type === 'multiple') {
    if (options.length < 2) throw new Error('选择题至少需要 2 个选项');
    if (options.length > MAX_IMPORT_OPTIONS) throw new Error('选择题最多支持 26 个选项');
    if (answer === '') throw new Error('选择题缺少答案');
    correct = parseChoiceIndexes(answer, options, type);
    if (type === 'single' && correct.length !== 1) throw new Error('单选题只能有一个答案');
    finalOptions = options;
  } else if (type === 'fill') {
    answerText = answer || back;
    if (answerText === '') throw new Error('填空题缺少答案');
  } else if (type === 'flashcard') {
    answerText = back || answer;
    if (answerText === '') throw new Error('记忆卡缺少 back 列');
  } else {
    throw new Error('不支持的题型');
  }

  const question = {
    type,
    deck,
    stem,
    options: finalOptions,
    correct,
    answerText,
    explanation,
    tags,
  };
  question.id = buildQuestionId(question);
  warnings.push(...qualityWarnings(question));
  return { question, warnings };
}

function parseCsv(text, defaultDeck) {
  const cleaned = text.trim();
  const delimiter = detectDelimiter(cleaned);
  const questions = [];
  const errors = [];
  const warnings = [];

  let rows;
  try {
    rows = parseCsvRows(cleaned, delimiter);
  } catch (error) {
    return { questions, errors: [`CSV 解析失败：${error.message}`], warnings };
  }
  if (rows.length === 0) {
    return { questions, errors: ['CSV 文件为空'], warnings };
  }

  const headerIndex = rows.findIndex((row) => row.some((value) => value.trim() !== ''));
  if (headerIndex < 0) {
    return { questions, errors: ['CSV 缺少表头'], warnings };
  }

  let layout;
  try {
    layout = buildCsvLayout(rows[headerIndex]);
  } catch (error) {
    return { questions, errors: [`${error.message}`], warnings };
  }

  const ids = new Set();
  for (let index = headerIndex + 1; index < rows.length; index += 1) {
    const row = rows[index];
    if (row.every((value) => value.trim() === '')) continue;
    try {
      const parsed = parseCsvRow(row, layout, defaultDeck);
      if (ids.has(parsed.question.id)) {
        errors.push(`第 ${index + 1} 行：与前面的题目重复，已跳过`);
      } else {
        ids.add(parsed.question.id);
        questions.push(parsed.question);
        for (const warning of parsed.warnings) {
          warnings.push(`第 ${index + 1} 行：${warning}`);
        }
      }
    } catch (error) {
      errors.push(`第 ${index + 1} 行：${error.message || '格式不正确'}`);
    }
  }

  if (questions.length === 0 && errors.length === 0) {
    errors.push('没有识别到题目，请检查表头和数据');
  }
  return { questions, errors, warnings };
}

function decodeFileBytes(bytes) {
  if (
    bytes.length >= 3 &&
    bytes[0] === 0xef &&
    bytes[1] === 0xbb &&
    bytes[2] === 0xbf
  ) {
    return new TextDecoder('utf-8').decode(bytes.subarray(3));
  }
  if (bytes.length >= 2 && bytes[0] === 0xff && bytes[1] === 0xfe) {
    return new TextDecoder('utf-16le').decode(bytes.subarray(2));
  }
  if (bytes.length >= 2 && bytes[0] === 0xfe && bytes[1] === 0xff) {
    return new TextDecoder('utf-16be').decode(bytes.subarray(2));
  }
  try {
    return new TextDecoder('utf-8', { fatal: true }).decode(bytes);
  } catch {
    return new TextDecoder('gb18030').decode(bytes);
  }
}

function fallbackDeckFromPath(file) {
  const base = path.basename(file);
  const dot = base.lastIndexOf('.');
  const stem = dot >= 0 ? base.slice(0, dot) : base;
  return stem.trim() || '导入题库';
}

function parseText(text, fallbackDeck) {
  const cleaned = text.trim();
  if (cleaned === '') return { questions: [], errors: ['文件为空'], warnings: [] };
  if (cleaned.startsWith('[') || cleaned.startsWith('{')) {
    return parseJson(cleaned, fallbackDeck);
  }
  return parseCsv(cleaned, fallbackDeck);
}

function printIssues(kind, issues) {
  for (const issue of issues.slice(0, MAX_PRINTED_ISSUES)) {
    console.log(`    [${kind}] ${issue}`);
  }
  if (issues.length > MAX_PRINTED_ISSUES) {
    console.log(`    ... 另有 ${issues.length - MAX_PRINTED_ISSUES} 条 ${kind}`);
  }
}

function printResult(file, result) {
  const counts = Object.fromEntries(TYPE_VALUES.map((type) => [type, 0]));
  for (const question of result.questions) counts[question.type] += 1;
  const summary = TYPE_VALUES.filter((type) => counts[type] > 0)
    .map((type) => `${type}=${counts[type]}`)
    .join(', ');

  if (result.errors.length > 0) {
    console.log(`FAIL ${file}`);
  } else {
    console.log(`PASS ${file}`);
  }
  if (result.questions.length > 0) {
    console.log(`  题卡: ${result.questions.length}${summary === '' ? '' : ` (${summary})`}`);
  }
  if (result.errors.length > 0) {
    console.log('  errors:');
    printIssues('error', result.errors);
  }
  if (result.warnings.length > 0) {
    console.log('  warnings:');
    printIssues('warn', result.warnings);
  }
}

function main() {
  const args = process.argv.slice(2);
  if (args.length === 0 || args.includes('-h') || args.includes('--help')) {
    console.log('用法: node validate-cards.mjs <题库文件> [<题库文件> ...]');
    process.exit(args.length === 0 ? 1 : 0);
  }

  let hasErrors = false;
  for (const file of args) {
    if (file.startsWith('-')) {
      console.log(`FAIL ${file}`);
      console.log('  errors:');
      console.log(`    [error] 未识别的选项「${file}」`);
      hasErrors = true;
      continue;
    }

    let stat;
    try {
      stat = fs.statSync(file);
      if (!stat.isFile()) throw new Error('不是文件');
    } catch (error) {
      console.log(`FAIL ${file}`);
      console.log('  errors:');
      console.log(`    [error] 无法读取：${error.message}`);
      hasErrors = true;
      continue;
    }

    if (stat.size > MAX_FILE_BYTES) {
      console.log(`FAIL ${file}`);
      console.log('  errors:');
      console.log(`    [error] 文件超过 20 MB 限制（${stat.size} 字节）`);
      hasErrors = true;
      continue;
    }

    let text;
    try {
      text = decodeFileBytes(fs.readFileSync(file)).replace(/^\uFEFF/, '');
    } catch (error) {
      console.log(`FAIL ${file}`);
      console.log('  errors:');
      console.log(`    [error] 无法读取：${error.message}`);
      hasErrors = true;
      continue;
    }

    const result = parseText(text, fallbackDeckFromPath(file));
    if (result.errors.length > 0) hasErrors = true;
    printResult(file, result);
  }

  process.exit(hasErrors ? 1 : 0);
}

main();
