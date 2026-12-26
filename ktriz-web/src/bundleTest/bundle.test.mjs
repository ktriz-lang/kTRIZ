// Checks the assembled bundle as a consumer sees it. Node.js built-ins only.
// Usage: node bundle.test.mjs <bundle directory>
import assert from "node:assert/strict";
import { copyFileSync, mkdtempSync, readFileSync, rmSync, statSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { after, test } from "node:test";
import { pathToFileURL } from "node:url";

const bundle = process.argv[2];
const FILES = [
  "ktriz-web.mjs",
  "ktriz-web.d.mts",
  "ktriz-web.json",
  "LICENSE",
  "NOTICE",
  "THIRD-PARTY-NOTICES.txt",
];
const EXPORTS = ["catalog", "lookupMatrix", "validateModel"];
const MAX_BYTES = 450 * 1024;

const read = (name) => readFileSync(join(bundle, name), "utf8");

// Loaded from a directory outside the repository: the file must stand on its own.
const isolated = mkdtempSync(join(tmpdir(), "ktriz-web-"));
after(() => rmSync(isolated, { recursive: true, force: true }));
copyFileSync(join(bundle, "ktriz-web.mjs"), join(isolated, "ktriz-web.mjs"));
const web = await import(pathToFileURL(join(isolated, "ktriz-web.mjs")).href);

test("all files are there", () => {
  for (const name of FILES) assert.ok(statSync(join(bundle, name)).size > 0, name);
});

test("the module has no dependencies and no source map", () => {
  const code = read("ktriz-web.mjs");
  assert.doesNotMatch(code, /(?<![\w$.])import\s*[("'{*]/);
  assert.doesNotMatch(code, /(?<![\w$.])import\s+[\w$]+\s*(,|from\b)/);
  assert.doesNotMatch(code, /(?<![\w$.])export\s*(\*|\{[^}]*\})\s*from\b/);
  assert.doesNotMatch(code, /(?<![\w$.])require\s*\(/);
  assert.doesNotMatch(code, /sourceMappingURL/);
});

test("exports exactly the three functions, typed", () => {
  assert.deepEqual(Object.keys(web).sort(), EXPORTS);
  const types = read("ktriz-web.d.mts");
  for (const name of EXPORTS) {
    assert.equal(typeof web[name], "function", name);
    assert.match(types, new RegExp(`export declare function ${name}\\(`));
  }
});

test("the functions answer", () => {
  const catalog = JSON.parse(web.catalog("de"));
  assert.equal(catalog.ok, true);
  assert.equal(catalog.parameters.length, 39);
  assert.equal(catalog.principles.length, 40);

  const cell = JSON.parse(web.lookupMatrix(1, 14, "en"));
  assert.deepEqual(cell.principles.map((p) => p.id), [28, 27, 18, 40]);

  const model = JSON.stringify({
    format: "ktriz-model",
    version: 1,
    kind: "contradiction",
    improving: "SPEED",
    worsening: "STRENGTH",
  });
  assert.equal(JSON.parse(web.validateModel(model)).kind, "contradiction");
  assert.equal(JSON.parse(web.validateModel(undefined)).error.code, "invalid_input");
  assert.equal(JSON.parse(web.lookupMatrix()).error.code, "invalid_input");
  assert.equal(JSON.parse(web.catalog()).error.code, "invalid_input");
});

test("the module is minified and free of unused catalogues", () => {
  const size = statSync(join(bundle, "ktriz-web.mjs")).size;
  assert.ok(size < MAX_BYTES, `${size} bytes`);
});

test("the info file names version and commit", () => {
  const info = JSON.parse(read("ktriz-web.json"));
  assert.equal(info.name, "ktriz-web");
  assert.ok(info.ktrizVersion.length > 0);
  assert.match(info.commit, /^([0-9a-f]{40}|unknown)$/);
  assert.ok([true, false, null].includes(info.dirty));
});
