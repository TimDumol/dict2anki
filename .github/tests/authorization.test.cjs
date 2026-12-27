// Run with: node --test .github/tests/authorization.test.cjs
// Execute the actual trusted-base workflow gate, without credentials or network.
const {readFileSync} = require('node:fs');
const {test} = require('node:test');
const assert = require('node:assert/strict');
const workflow = readFileSync('.github/workflows/security.yml', 'utf8');
const script = workflow.split('          script: |\n')[1].split('\n  scan:')[0]
  .split('\n').map(line => line.replace(/^            /, '')).join('\n');
const execute = new (Object.getPrototypeOf(async function () {}).constructor)(
  'github', 'context', 'core', 'process', script);
const sha = 'a'.repeat(40);
const before = 'b'.repeat(40);
const owner = {id: 49169, type: 'User', login: 'TimDumol'};
const bot = {id: 49699333, type: 'Bot', login: 'dependabot[bot]'};
const outsider = {id: 123, type: 'User', login: 'outsider'};
const commit = () => ({sha, author: {...owner}, committer: {...owner}, commit: {verification: {verified: false}}});
function fixture(eventName = 'push') {
  const state = {
    sender: {...owner}, rerunner: {...owner}, commits: [commit()], head: commit(),
    comparisonStatus: 'ahead', output: undefined,
    pr: {number: 1, state: 'open', user: {...owner}, commits: 1,
      base: {ref: 'main', repo: {full_name: 'TimDumol/dict2anki'}},
      head: {sha, repo: {full_name: 'TimDumol/dict2anki', owner: {...owner}}}}
  };
  const context = {eventName, repo: {owner: 'TimDumol', repo: 'dict2anki'}, ref: 'refs/heads/main',
    payload: {sender: state.sender, before, after: sha, deleted: false, forced: false,
      pull_request: {number: 1, head: {sha}}}};
  const github = {rest: {
    users: {getByUsername: async () => ({data: state.rerunner})},
    pulls: {get: async () => ({data: state.pr}), listCommits: Symbol('listCommits')},
    repos: {
      compareCommitsWithBasehead: async ({page = 1}) => ({data: {
        status: state.comparisonStatus, total_commits: state.commits.length,
        commits: state.commits.slice((page - 1) * 100, page * 100)}}),
      getCommit: async () => ({data: state.head})
    }}, paginate: async () => state.commits};
  return {state, context, run: () => execute(github, context,
    {setOutput: (name, value) => {state.output = value;}},
    {env: {GITHUB_TRIGGERING_ACTOR: 'TimDumol'}})};
}
for (const event of ['push', 'pull_request_target']) {
  test(`${event}: owner passes and outputs exact SHA`, async () => {
    const f = fixture(event); await f.run(); assert.equal(f.state.output, sha);
  });
  for (const [label, mutate] of [
    ['bot sender', f => Object.assign(f.state.sender, bot)],
    ['outsider sender', f => Object.assign(f.state.sender, outsider)],
    ['bot rerun', f => {f.state.rerunner = bot;}],
    ['outsider rerun', f => {f.state.rerunner = outsider;}],
    ['bot author', f => {f.state.commits[0].author = bot;}],
    ['outsider author', f => {f.state.commits[0].author = outsider;}],
    ['unlinked author', f => {f.state.commits[0].author = null;}],
    ['bot committer', f => {f.state.commits[0].committer = bot;}],
    ['outsider committer', f => {f.state.commits[0].committer = outsider;}],
    ['unverified web-flow', f => {f.state.commits[0].committer = {id: 19864447, login: 'web-flow'};}],
    ['different fetched head author', f => {f.state.head.author = bot;}],
    ['changed final SHA', f => {f.state.commits[0].sha = before;}],
  ]) {
    test(`${event}: denies ${label}`, async () => {
      const f = fixture(event); mutate(f); await assert.rejects(f.run());
      assert.equal(f.state.output, undefined);
    });
  }
  test(`${event}: verified GitHub web committer with owner author passes`, async () => {
    const f = fixture(event);
    f.state.commits[0].committer = {id: 19864447, login: 'web-flow'};
    f.state.commits[0].commit.verification.verified = true;
    await f.run(); assert.equal(f.state.output, sha);
  });
}
for (const [label, mutate] of [
  ['fork', f => {f.state.pr.head.repo.full_name = 'outsider/dict2anki';}],
  ['missing head repository', f => {f.state.pr.head.repo = null;}],
  ['bot PR author', f => {f.state.pr.user = bot;}],
  ['outsider PR author', f => {f.state.pr.user = outsider;}],
  ['closed PR', f => {f.state.pr.state = 'closed';}],
  ['different base', f => {f.state.pr.base.ref = 'other';}],
  ['stale head', f => {f.state.pr.head.sha = before;}],
  ['incomplete commit listing', f => {f.state.pr.commits = 2;}],
  ['too many commits', f => {f.state.pr.commits = 251;}],
  ['no commits', f => {f.state.pr.commits = 0;}],
]) {
  test(`PR denies ${label}`, async () => {
    const f = fixture('pull_request_target'); mutate(f); await assert.rejects(f.run());
    assert.equal(f.state.output, undefined);
  });
}
for (const [label, mutate] of [
  ['force push', f => {f.context.payload.forced = true;}],
  ['deletion', f => {f.context.payload.deleted = true;}],
  ['initial branch', f => {f.context.payload.before = '0'.repeat(40);}],
  ['wrong branch', f => {f.context.ref = 'refs/heads/other';}],
  ['diverged push', f => {f.state.comparisonStatus = 'diverged';}],
  ['too many commits', f => {f.state.commits = Array.from({length: 251}, commit);}],
  ['empty push', f => {f.state.commits = [];}],
  ['invalid SHA', f => {f.context.payload.after = 'unsafe';}],
]) {
  test(`push denies ${label}`, async () => {
    const f = fixture(); mutate(f); await assert.rejects(f.run());
    assert.equal(f.state.output, undefined);
  });
}
test('push paginates beyond 100 commits and checks every author', async () => {
  const f = fixture(); f.state.commits = Array.from({length: 201}, commit);
  await f.run(); assert.equal(f.state.output, sha);
  f.state.output = undefined; f.state.commits[150].author = bot;
  await assert.rejects(f.run()); assert.equal(f.state.output, undefined);
});
test('unsupported events fail closed', async () => {
  await assert.rejects(fixture('workflow_dispatch').run());
});
test('workflow keeps all executable jobs behind authorization', () => {
  assert.match(workflow, /github\.actor_id == '49169'/);
  assert.match(workflow, /github\.repository_owner_id == '49169'/);
  assert.match(workflow, /github\.event\.sender\.id == 49169/);
  assert.match(workflow, /github\.triggering_actor == 'TimDumol'/);
  assert.doesNotMatch(workflow, /^  (pull_request|workflow_run|workflow_dispatch):/m);
  assert.equal((workflow.match(/needs: authorize/g) || []).length, 2);
  assert.match(workflow, /needs: \[authorize, scan, build\]/);
  assert.equal((workflow.match(/contents: write/g) || []).length, 1);
  for (const job of ['authorize', 'scan', 'build', 'release']) {
    const body = workflow.split(`  ${job}:\n`)[1].split(/\n  [a-z]+:/)[0];
    const guard = body.split('    if: >-\n')[1].split(/\n    [a-z-]+:/)[0];
    assert.match(guard, /github\.actor_id == '49169'/, `${job} checks original actor`);
    assert.match(guard, /github\.triggering_actor == 'TimDumol'/,
      `${job} checks rerunner independently of a cached authorization result`);
  }
  for (const action of workflow.matchAll(/uses: ([^\s]+)/g)) {
    assert.match(action[1], /@[a-f0-9]{40}$/);
  }
});
