const log = document.getElementById('log');
const input = document.getElementById('cmd');
const grid = document.getElementById('grid');
const where = document.getElementById('where');
const handList = document.getElementById('hand-list');
const bagList = document.getElementById('bag-list');
const cmdList = document.getElementById('cmd-list');
const cmdSearch = document.getElementById('cmd-search');
const previewBody = document.getElementById('preview-body');
const toasts = document.getElementById('toasts');
const historyEl = document.getElementById('history');
const historyList = document.getElementById('history-list');
const bagEl = document.getElementById('bag');
const bagWindow = document.getElementById('bag-window');
const bagTitle = document.getElementById('bag-title');
const playerNameEl = document.getElementById('player-name');
const hpFill = document.getElementById('hp-fill');
const hpText = document.getElementById('hp-text');
const playerStatuses = document.getElementById('player-statuses');
const goalList = document.getElementById('goal-list');
const goalProgress = document.getElementById('goal-progress');
const goalsDrawer = document.getElementById('goals-drawer');
const titleEl = document.getElementById('title');

/** 全部事件（玩家相关 + 次要），供"事件历史"抽屉使用。 */
const historyLines = [];

let view = null;
let selected = null;
let playerName = '';

function el(tag, cls, text) {
    const node = document.createElement(tag);
    if (cls) node.className = cls;
    if (text !== undefined && text !== null) node.textContent = text;
    return node;
}

/** 按输出开头的标记决定颜色，标记由后端生成。 */
function classify(line) {
    // 玩家掉血：不管有没有 NPC 前缀，都标红
    if (/生命\s*-/.test(line) && (!playerName || line.includes(playerName))) return 'damage';
    if (line.startsWith('[变化]')) return 'change';
    if (line.startsWith('[叙述]')) return 'narrate';
    if (line.startsWith('[提示]')) return 'hint';
    if (line.startsWith('[状态]')) return 'status';
    if (line.startsWith('[事件]')) return 'event';
    if (line.startsWith('[时间]')) return 'time';
    return 'msg';
}

/**
 * 次要事件 = 带 NPC 名字前缀、且**与玩家无关**的行。
 * 例：`哥布林#5: [变化] 哥布林#5 → 空地 (5,4)` 是次要的；
 *     `哥布林#5: [变化] 玩家#3 生命 -4 → 16` 虽然也是 NPC 干的，但必须留在主日志。
 */
function isAmbient(text) {
    if (!/^[^\[\]:]+:\s*\[/.test(text)) return false;
    if (playerName && text.includes(playerName)) return false;
    if (text.includes(' 你')) return false;
    return true;
}

/** 这是"某物移动"那一行：[变化] 名字 → 空间 (x,y)。 */
function isMoveLine(text) {
    return /^\[变化\] [^\s]+ → /.test(text);
}

/**
 * @param quiet 这条输出来自"移动"命令。移动只降级**它自己那两行**
 *              （命令回显 + 移动结果），不影响同一批里的其它事件 ——
 *              移动时被哥布林打了一下，那一下必须留在主日志。
 */
function appendLine(text, quiet) {
    historyLines.push(text);

    const ownMove = quiet === true && (text.startsWith('> move') || isMoveLine(text));
    if (isAmbient(text) || ownMove) {
        pushToast(text);
        if (!historyEl.classList.contains('hidden')) renderHistory();
        return;
    }

    const line = el('div', classify(text), text);
    log.appendChild(line);
    log.scrollTop = log.scrollHeight;
    if (!historyEl.classList.contains('hidden')) renderHistory();
}

/** 角落提示：弹一下就消失，最多同时 6 条。 */
function pushToast(text) {
    const toast = el('div', 'toast', text);
    toasts.appendChild(toast);
    while (toasts.children.length > 6) toasts.firstChild.remove();
    setTimeout(() => toast.remove(), 3800);
}

function renderHistory() {
    historyList.innerHTML = '';
    for (const text of historyLines) {
        historyList.appendChild(el('div', classify(text), text));
    }
    historyList.scrollTop = historyList.scrollHeight;
}

function shortName(name) {
    return name.length <= 1 ? name : name.slice(0, 1);
}

function miniButton(label, command) {
    const button = el('button', 'mini', label);
    button.addEventListener('click', () => send(command));
    return button;
}

function entityRow(entity, buttons) {
    const row = el('div', 'row');
    row.appendChild(el('span', 'name ' + entity.kind, entity.name));
    row.appendChild(el('span', 'sum', entity.summary || ''));

    const actions = el('span', 'actions');
    for (const button of buttons) actions.appendChild(button);
    row.appendChild(actions);
    return row;
}

async function refresh() {
    try {
        view = await (await fetch('/api/view')).json();
    } catch (err) {
        appendLine('[提示] 视窗刷新失败: ' + err);
        return;
    }
    render();
    if (selected) await loadCell(selected.x, selected.y);
}

function render() {
    if (!view) return;

    playerName = view.playerName || '';
    titleEl.textContent = 'TextRPG ' + (view.version || '');
    document.title = titleEl.textContent;
    const width = view.width || 0;
    const height = view.height || 0;
    const actor = view.actor || { x: null, y: null };
    const sight = view.sight || 0;
    const viewRange = Math.max(sight, view.view || sight);

    where.textContent = view.space
        ? view.space + '  (' + (actor.x ?? '-') + ',' + (actor.y ?? '-') + ')  ·  ' + timeText(view.time)
        : '不在任何地方';

    renderGrid(width, height, actor, sight, viewRange);
    renderInventory();
    renderGoals();
    renderCommands();
    renderPlayer();
    if (!bagEl.classList.contains('hidden')) renderBagWindow();
}

function timeText(seconds) {
    if (seconds === undefined || seconds === null || seconds === '') return '';
    const total = Math.max(0, Math.floor(seconds));
    const h = Math.floor(total / 3600);
    const m = Math.floor((total % 3600) / 60);
    const s = total % 60;
    return '第 ' + h + ' 时 ' + m + ' 分 ' + s + ' 秒';
}

function renderGrid(width, height, actor, sight, viewRange) {
    grid.innerHTML = '';
    if (!width || !height || actor.x === null) {
        const empty = el('div', 'cell', '这里没有网格');
        empty.style.width = 'auto';
        empty.style.padding = '8px 10px';
        empty.style.cursor = 'default';
        grid.appendChild(empty);
        return;
    }

    // 相机窗口：固定 9×9，跟着玩家走；地图本身不动
    const winW = view.viewWidth || width;
    const winH = view.viewHeight || height;
    const originX = (view.viewOriginX === undefined) ? 0 : view.viewOriginX;
    const originY = (view.viewOriginY === undefined) ? 0 : view.viewOriginY;

    const size = 30;
    grid.style.gridTemplateColumns = 'repeat(' + winW + ', ' + size + 'px)';

    const rows = view.terrain;
    const byCell = new Map();
    for (const entity of (view.entities || [])) {
        if (entity.x === null || entity.y === null) continue;
        const key = entity.x + ',' + entity.y;
        if (!byCell.has(key)) byCell.set(key, []);
        byCell.get(key).push(entity);
    }

    for (let j = 0; j < winH; j++) {
        for (let i = 0; i < winW; i++) {
            const x = originX + i;
            const y = originY + j;
            const distance = Math.max(Math.abs(x - actor.x), Math.abs(y - actor.y));
            const interactive = distance <= sight;

            const cell = el('div', 'cell');
            cell.style.width = size + 'px';
            cell.style.height = size + 'px';
            if (interactive) cell.classList.add('active');
            if (selected && selected.x === x && selected.y === y) cell.classList.add('selected');

            const occupants = byCell.get(x + ',' + y) || [];
            const tile = rows && rows[j] ? rows[j][i] : null;

            if (tile === ' ') {
                cell.classList.add('void');
                cell.textContent = '';
            } else if (tile) {
                paintTerrain(cell, tile);
            }

            if (x === actor.x && y === actor.y) {
                cell.classList.add('actor');
                cell.textContent = '@';
                cell.title = ['你'].concat(occupants.map(e => e.name)).join('、');
            } else if (occupants.length) {
                cell.classList.add(occupants[0].kind);
                cell.textContent = occupants[0].symbol || '?';
                cell.title = occupants.map(e => e.name + (e.summary ? '（' + e.summary + '）' : '')).join('、');
                if (occupants.length > 1) {
                    cell.appendChild(el('span', 'more', '+' + (occupants.length - 1)));
                }
            } else if (tile && tile !== ' ') {
                cell.textContent = tile === '.' ? '' : tile;
            }

            cell.addEventListener('click', () => {
                selected = { x, y };
                render();
                loadCell(x, y);
            });

            // 右键：只有 3×3 可交互区域能走一步
            cell.addEventListener('contextmenu', event => {
                event.preventDefault();
                if (!interactive) {
                    appendLine('[提示] 够不着，走近一点再动手');
                    return;
                }
                if (distance === 0) return;

                const direction = directionName(x - actor.x, y - actor.y);
                if (direction) send('move ' + direction);
            });

            grid.appendChild(cell);
        }
    }
}

/** 地形着色。# T ~ 挡路，+ 是门。 */
function paintTerrain(cell, tile) {
    if (tile === '#') cell.classList.add('wall');
    else if (tile === 'T') cell.classList.add('tree');
    else if (tile === '~') cell.classList.add('water');
    else if (tile === '+') cell.classList.add('door');
}

async function loadCell(x, y) {
    previewBody.innerHTML = '';
    previewBody.appendChild(el('span', 'empty', '加载中…'));

    let data;
    try {
        data = await (await fetch('/api/cell?x=' + x + '&y=' + y)).json();
    } catch (err) {
        previewBody.innerHTML = '';
        previewBody.appendChild(el('span', 'empty', '预览失败'));
        return;
    }

    previewBody.innerHTML = '';

    const title = (data.space || '?') + ' (' + data.x + ',' + data.y + ')'
        + (data.distance >= 0 ? ' · 距离 ' + data.distance : '');
    previewBody.appendChild(el('div', 'group-label', title));

    if (!data.visible) {
        previewBody.appendChild(el('span', 'empty', '看不清（视距外）'));
        return;
    }
    if (!data.entities || data.entities.length === 0) {
        previewBody.appendChild(el('span', 'empty', '空的'));
        return;
    }

    for (const entity of data.entities) {
        const buttons = [miniButton('查看', 'look ' + entity.name)];
        const near = entity.distance >= 0 && entity.distance <= 1;
        if (near && entity.kind === 'item') buttons.push(miniButton('拿', 'take ' + entity.name));
        if (near && entity.lootable) buttons.push(miniButton('搜刮', 'loot ' + entity.name));
        if (near && entity.kind === 'creature' && !entity.summary.includes('已倒下')) {
            buttons.push(miniButton('打', 'attack ' + entity.name));
        }
        previewBody.appendChild(entityRow(entity, buttons));
    }
}

function renderInventory() {
    handList.innerHTML = '';
    bagList.innerHTML = '';

    const hand = view.hand || [];
    const bag = view.bag || [];

    if (hand.length === 0) handList.appendChild(el('span', 'empty', '空手'));
    for (const item of hand) {
        const buttons = [
            miniButton('查看', 'look ' + item.name),
            miniButton('收进背包', 'stow ' + item.name),
            miniButton('放下', 'drop ' + item.name)
        ];
        if (item.equippable) buttons.push(miniButton('装备', 'equip ' + item.name));
        handList.appendChild(entityRow(item, buttons));
    }

    if (bag.length === 0) bagList.appendChild(el('span', 'empty', '背包是空的'));
    for (const item of bag) {
        bagList.appendChild(entityRow(item, [
            miniButton('查看', 'look ' + item.name),
            miniButton('拿在手上', 'hold ' + item.name)
        ]));
    }
}

function renderBagWindow() {
    if (!view) return;

    bagWindow.innerHTML = '';
    const bag = view.bag || [];
    const name = view.bagName || '背包';
    bagTitle.textContent = name + ' · ' + bag.length + ' 件';

    if (bag.length === 0) {
        bagWindow.appendChild(el('span', 'empty', '背包是空的'));
        return;
    }
    for (const item of bag) {
        bagWindow.appendChild(entityRow(item, [
            miniButton('查看', 'look ' + item.name),
            miniButton('拿在手上', 'hold ' + item.name)
        ]));
    }
}

function renderPlayer() {
    if (!view || !view.player) return;
    const p = view.player;

    playerNameEl.textContent = p.name || '玩家';

    const hp = Number(p.hp ?? 0);
    const max = Number(p.hpMax ?? hp);
    hpText.textContent = max > 0 ? fmtNumber(hp) + ' / ' + fmtNumber(max) : fmtNumber(hp);

    const ratio = max > 0 ? hp / max : 0;
    hpFill.style.width = Math.max(0, Math.min(100, ratio * 100)) + '%';
    hpFill.style.background = ratio <= 0.3 ? '#e07a7a' : '#7fd18b';

    playerStatuses.innerHTML = '';
    for (const st of p.statuses || []) {
        const presence = st.remaining < 0;
        const text = presence ? st.label : st.label + ' ' + st.remaining + 's';
        playerStatuses.appendChild(
            el('span', 'status-chip' + (presence ? ' presence' : ''), text));
    }
}

function fmtNumber(value) {
    const n = Number(value);
    if (!Number.isFinite(n)) return String(value);
    return Number.isInteger(n) ? String(n) : String(Math.round(n * 100) / 100);
}

function renderGoals() {
    if (!view) return;
    const goals = view.goals || [];
    const done = goals.filter(g => g.done).length;
    goalProgress.textContent = goals.length ? done + ' / ' + goals.length : '';
    goalList.innerHTML = '';

    if (!goals.length) {
        goalList.appendChild(el('span', 'empty', '没有里程碑'));
        return;
    }

    for (const goal of goals) {
        const row = el('div', 'goal-row' + (goal.done ? ' done' : ''));
        row.appendChild(el('span', 'goal-check', goal.done ? '✓' : '○'));
        const body = el('div', 'goal-body');
        body.appendChild(el('span', 'goal-title', goal.title));
        if (goal.hint) body.appendChild(el('span', 'goal-hint', goal.hint));
        row.appendChild(body);
        goalList.appendChild(row);
    }
}

function renderCommands() {
    if (!view) return;

    const query = (cmdSearch.value || '').trim().toLowerCase();
    cmdList.innerHTML = '';

    const items = (view.commands || []).filter(c => {
        if (!query) return true;
        return c.label.toLowerCase().includes(query)
            || c.key.toLowerCase().includes(query)
            || c.usage.toLowerCase().includes(query);
    });

    if (items.length === 0) {
        cmdList.appendChild(el('span', 'empty', '没有匹配的命令'));
        return;
    }

    for (const command of items) {
        const row = el('div', 'cmd-row');
        row.appendChild(el('span', 'cmd-label', command.label));
        row.appendChild(el('span', 'cmd-usage', command.usage));
        row.addEventListener('click', () => {
            input.value = command.key + ' ';
            input.focus();
        });
        cmdList.appendChild(row);
    }
}

/** 把"往哪边挪"翻译成方向名。只认一格（右键永远是迈一步）。 */
function directionName(dx, dy) {
    const sx = Math.sign(dx);
    const sy = Math.sign(dy);
    const table = {
        '0,-1': '北', '0,1': '南', '-1,0': '西', '1,0': '东',
        '-1,-1': '西北', '1,-1': '东北', '-1,1': '西南', '1,1': '东南'
    };
    return table[sx + ',' + sy] || null;
}

async function send(command) {
    // 移动降级：命令行回显和 [变化] 行都进角落；主日志只留提示/叙述/事件
    const quiet = /^move\s/.test(command);

    appendLine('> ' + command, quiet);
    try {
        const response = await fetch('/api/command', { method: 'POST', body: command });
        const text = await response.text();
        if (text) text.split('\n').forEach(line => appendLine(line, quiet));
    } catch (err) {
        appendLine('[提示] 请求失败: ' + err);
    }
    await refresh();
}

document.getElementById('form').addEventListener('submit', event => {
    event.preventDefault();
    const command = input.value.trim();
    if (!command) return;
    input.value = '';
    send(command);
});

document.getElementById('reset').addEventListener('click', async () => {
    if (!window.confirm('重置会开始新游戏：当前世界和里程碑清空，旧存档会备份为 .bak 后立即保存新进度。确定？')) {
        return;
    }
    selected = null;
    historyLines.length = 0;
    toasts.innerHTML = '';
    historyList.innerHTML = '';
    const response = await fetch('/api/reset', { method: 'POST' });
    appendLine(await response.text());
    await refresh();
});

document.getElementById('save').addEventListener('click', async () => {
    const response = await fetch('/api/save', { method: 'POST' });
    appendLine('[提示] ' + await response.text());
});

document.getElementById('load').addEventListener('click', async () => {
    const response = await fetch('/api/load', { method: 'POST' });
    const text = await response.text();
    if (!response.ok) {
        appendLine('[提示] ' + text);
        return;
    }

    selected = null;
    historyLines.length = 0;
    historyList.innerHTML = '';
    toasts.innerHTML = '';
    appendLine('[提示] ' + text);
    await refresh();
});

document.getElementById('goals-open').addEventListener('click', () => {
    bagEl.classList.add('hidden');
    historyEl.classList.add('hidden');
    goalsDrawer.classList.remove('hidden');
});

document.getElementById('goals-close').addEventListener('click', () => {
    goalsDrawer.classList.add('hidden');
});

document.getElementById('history-btn').addEventListener('click', () => {
    goalsDrawer.classList.add('hidden');
    historyEl.classList.remove('hidden');
    renderHistory();
});

document.getElementById('history-close').addEventListener('click', () => {
    historyEl.classList.add('hidden');
});

document.getElementById('bag-open').addEventListener('click', () => {
    goalsDrawer.classList.add('hidden');
    bagEl.classList.remove('hidden');
    renderBagWindow();
});

document.getElementById('bag-close').addEventListener('click', () => {
    bagEl.classList.add('hidden');
});

document.addEventListener('keydown', (event) => {
    if (event.key !== 'Escape') return;
    bagEl.classList.add('hidden');
    historyEl.classList.add('hidden');
    goalsDrawer.classList.add('hidden');
});

cmdSearch.addEventListener('input', renderCommands);

refresh();
