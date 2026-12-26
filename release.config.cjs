const contributors = require("./settings/contributors/contributors.json");

const ATTRIBUTE_OWNER_ONLY_ENTRIES = true;

const ownerLogin = contributors.find((contributor) => contributor.owner).login;
const knownLogins = new Map(contributors.map((contributor) => [contributor.login.toLowerCase(), contributor.login]));

knownLogins.set("rafareborn", ownerLogin);

const NOREPLY_EMAIL = /^(?:\d+\+)?([^@]+)@users\.noreply\.github\.com$/i;
const CO_AUTHOR_TRAILER = /^co-authored-by:[ \t]*(.*?)[ \t]*<([^>]*)>[ \t]*$/gim;
const CO_AUTHOR_LINE = /^co-authored-by:.*$/gim;
const AUTOMATED_IDENTITY = /\[bot\]|-bot$|^(?:claude|copilot|codex|cursor|gemini|devin|aider)\b|\+copilot@|@(?:anthropic|openai|cursor)\.com$/i;
const GITHUB_LOGIN = /^[a-z\d](?:[a-z\d]|-(?=[a-z\d])){0,38}$/i;

function identify(name, email, allowPlainName) {
  if (AUTOMATED_IDENTITY.test(name) || AUTOMATED_IDENTITY.test(email)) {
    return null;
  }
  const noreply = NOREPLY_EMAIL.exec(email);
  const noreplyLogin = noreply && GITHUB_LOGIN.test(noreply[1]) ? noreply[1] : null;
  const login = knownLogins.get((noreplyLogin ?? name).toLowerCase()) ?? noreplyLogin;
  if (login) {
    return {
      key: login.toLowerCase(),
      owner: login.toLowerCase() === ownerLogin.toLowerCase(),
      label: `[@${login}](https://github.com/${login})`,
    };
  }
  if (!allowPlainName || !name) {
    return null;
  }
  return { key: name.toLowerCase(), owner: false, label: name.replace(/[\\`*_~[\]<>]/g, "") };
}

function peopleOf(commit) {
  const people = [identify(commit.author?.name ?? "", commit.author?.email ?? "", true)];
  for (const [, name, email] of (commit.message ?? "").matchAll(CO_AUTHOR_TRAILER)) {
    people.push(identify(name, email, false));
  }
  const seen = new Set();
  return people.filter((person) => person && !seen.has(person.key) && seen.add(person.key));
}

function joinLabels(labels) {
  return labels.length > 1 ? `${labels.slice(0, -1).join(", ")} and ${labels.at(-1)}` : labels[0];
}

function attribute(commit) {
  const people = peopleOf(commit);
  if (!people.length || !(ATTRIBUTE_OWNER_ONLY_ENTRIES || people.some((person) => !person.owner))) {
    return commit;
  }
  return { ...commit, subject: `${commit.subject ?? commit.header} by ${joinLabels(people.map((person) => person.label))}` };
}

const TELEGRAM_CHANNEL_LINE =
  "📣 [Telegram Updates channel](https://t.me/PlayStoreAdblock) for new Play Store version checks and release notices.";
const LINKED_MENTION = /\[(@[\w-]+)\]\(https:\/\/github\.com\/[\w-]+\)/g;
const SKIP_CI_TAG = /\s*\[skip ci\]\s*$/i;

function withoutSkipCi(commit) {
  return {
    ...commit,
    subject: commit.subject?.replace(SKIP_CI_TAG, ""),
    header: commit.header?.replace(SKIP_CI_TAG, ""),
  };
}

module.exports = {
  repositoryUrl: "https://github.com/hxreborn/playstore-adblock.git",
  branches: ["main", "master", { name: "dev", prerelease: "beta" }],
  tagFormat: "v${version}",
  plugins: [
    ["@semantic-release/commit-analyzer", {
      preset: "conventionalcommits",
      releaseRules: [
        { type: "security", release: "patch" },
        { type: "refactor", release: "patch" },
        { scope: "deps", release: false },
      ],
    }],
    ["@semantic-release/release-notes-generator", {
      preset: "conventionalcommits",
      presetConfig: {
        types: [
          { type: "feat",     section: "Features" },
          { type: "fix",      section: "Bug Fixes" },
          { type: "perf",     section: "Performance Improvements" },
          { type: "security", section: "Security" },
          { type: "refactor", section: "Refactor" },
          { type: "revert",   section: "Reverts" },
          { type: "test",  hidden: true, effect: "hidden" },
          { type: "build", hidden: true, effect: "hidden" },
          { type: "docs",  hidden: true, effect: "hidden" },
          { type: "style", hidden: true, effect: "hidden" },
          { type: "ci",    hidden: true, effect: "hidden" },
          { type: "chore", hidden: true, effect: "hidden" },
        ],
      },
      writerOpts: {
        finalizeContext: (context) => ({
          ...context,
          noteGroups: (context.noteGroups ?? []).map((group) => ({
            ...group,
            notes: group.notes.map((note) => ({ ...note, text: note.text.replace(CO_AUTHOR_LINE, "").trim() })),
          })),
          commitGroups: context.commitGroups.map((group) => ({
            ...group,
            commits: group.commits.map(withoutSkipCi).map(attribute),
          })),
        }),
      },
    }],
    ["@semantic-release/exec", {
      prepareCmd: "bash .github/semantic-release-prepare.sh ${nextRelease.version}",
    }],
    "@semantic-release/changelog",
    ["@semantic-release/git", {
      assets: ["gradle.properties", "CHANGELOG.md", "settings/contributors/**"],
      message: "chore(release): ${nextRelease.version} [skip ci]",
    }],
    ["@semantic-release/github", {
      successCommentCondition: "<% return !branch.prerelease; %>",
      releaseBodyTemplate: `<%= nextRelease.notes.replace(${LINKED_MENTION}, "$1") %>\n\n---\n\n${TELEGRAM_CHANNEL_LINE}\n`,
      assets: [
        "gplay-adblock-v*-core-arm64-v8a.apk",
        "gplay-adblock-v*-full-arm64-v8a.apk",
        "gplay-adblock-v*-SHA256SUMS.txt",
      ],
    }],
  ],
};
