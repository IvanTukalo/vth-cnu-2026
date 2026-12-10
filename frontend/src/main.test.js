import { describe, it, expect, beforeEach, afterEach, vi } from 'vitest';
import {
    renderRosterUI,
    isValidMatchResult,
    resolveHalUrl,
    transferCaptain,
    prewarmCloudServices
} from './main.js';

describe('HATEOAS UI Contract Tests (ua.cdu.edu.fotius.fspm.valorant)', () => {
    beforeEach(() => {
        document.body.innerHTML = `
            <div id="auth-box"></div>
            <div id="user-select"></div>
            <div id="roster-header"></div>
            <div id="agents-grid"></div>
            <div id="hateoas-actions"></div>
        `;
    });

    it('GIVEN Roster response WITH _links.lock_in THEN renders Lock In button in DOM', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: { lock_in: { href: "/api/v1/rosters/r-101/lock", method: "POST" } }
        };
        renderRosterUI(mockRoster);
        const lockBtn = document.getElementById('lock-btn');
        expect(lockBtn).not.toBeNull();
        expect(lockBtn.textContent).toBe('LOCK IN ROSTER');
    });

    it("GIVEN null roster with reason 'unauthenticated' THEN shows Not Logged In prompt and pulses auth-box", () => {
        renderRosterUI(null, 'unauthenticated');
        const header = document.getElementById('roster-header');
        expect(header.textContent).toMatch(/Not Logged In/i);
        const gotoBtn = document.getElementById('goto-login-btn');
        expect(gotoBtn).not.toBeNull();
        expect(document.getElementById('auth-box').className).toMatch(/animate-pulse/);
    });

    it("GIVEN null roster with reason 'error' THEN clears any pulse and shows no login prompt", () => {
        renderRosterUI(null, 'error');
        const header = document.getElementById('roster-header');
        expect(header.innerHTML).toBe('');
        expect(document.getElementById('auth-box').className).not.toMatch(/animate-pulse/);
    });

    it('GIVEN authenticated roster THEN clears auth-box pulse left over from a prior prompt', () => {
        renderRosterUI(null, 'unauthenticated');
        expect(document.getElementById('auth-box').className).toMatch(/animate-pulse/);
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: {}
        };
        renderRosterUI(mockRoster);
        expect(document.getElementById('auth-box').className).not.toMatch(/animate-pulse/);
    });

    it('GIVEN ARCHIVED roster THEN renders UNARCHIVE ROSTER button', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "ARCHIVED", members: [],
            _links: { unarchive: { href: "/api/v1/rosters/r-101/unarchive", method: "POST" } }
        };
        renderRosterUI(mockRoster);
        const unarchiveBtn = Array.from(document.querySelectorAll('button')).find(b => b.textContent === 'UNARCHIVE ROSTER');
        expect(unarchiveBtn).not.toBeNull();
        expect(unarchiveBtn.className).toContain('bg-blue-600');
    });

    it('GIVEN DRAFT roster THEN does NOT render UNARCHIVE ROSTER button', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: {}
        };
        renderRosterUI(mockRoster);
        const unarchiveBtn = Array.from(document.querySelectorAll('button')).find(b => b.textContent === 'UNARCHIVE ROSTER');
        expect(unarchiveBtn).toBeUndefined();
    });

    it('GIVEN empty DRAFT roster (members: []) THEN renders 5 EMPTY slot placeholders', () => {
        const mockRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT", members: [],
            _links: { self: { href: "/api/v1/rosters/r-101", method: "GET" } }
        };
        renderRosterUI(mockRoster);
        const grid = document.getElementById('agents-grid');
        expect(grid.innerHTML).toContain('SLOT #1 EMPTY');
        expect(grid.innerHTML).toContain('SLOT #5 EMPTY');
    });

    it('GIVEN roster response with MISSING members field (malformed) THEN does not crash and renders empty slots', () => {
        const malformedRoster = {
            id: "r-101", mapName: "Ascent", status: "DRAFT",
            _links: { self: { href: "/api/v1/rosters/r-101", method: "GET" } }
        };
        expect(() => renderRosterUI(malformedRoster)).not.toThrow();
        expect(document.getElementById('agents-grid').innerHTML).toContain('SLOT #1 EMPTY');
    });
});

describe('Match submission result validation (no false success card)', () => {
    it('GIVEN a well-formed result THEN it is valid', () => {
        expect(isValidMatchResult({ matchId: 'm-1', deltaRR: 17, tierStatus: 'MAINTAINED' })).toBe(true);
    });

    it('GIVEN negative deltaRR THEN still valid', () => {
        expect(isValidMatchResult({ deltaRR: -12, tierStatus: 'DEMOTE' })).toBe(true);
    });

    it('GIVEN error body (no deltaRR/tierStatus) THEN invalid -> must NOT render green', () => {
        const errorBody = { _embedded: { errors: [{ message: 'Roster must be LOCKED' }] } };
        expect(isValidMatchResult(errorBody)).toBe(false);
    });

    it('GIVEN deltaRR missing or non-numeric THEN invalid', () => {
        expect(isValidMatchResult({ tierStatus: 'MAINTAINED' })).toBe(false);
        expect(isValidMatchResult({ deltaRR: 'not-a-number', tierStatus: 'MAINTAINED' })).toBe(false);
        expect(isValidMatchResult({ deltaRR: NaN, tierStatus: 'MAINTAINED' })).toBe(false);
    });

    it('GIVEN null/undefined body THEN invalid', () => {
        expect(isValidMatchResult(null)).toBe(false);
        expect(isValidMatchResult(undefined)).toBe(false);
        expect(isValidMatchResult({})).toBe(false);
    });
});

describe('resolveHalUrl (follow links, never rebuild routes)', () => {
    it('GIVEN an absolute cross-service href THEN used verbatim (frontend need not know the host)', () => {
        expect(resolveHalUrl('http://analytics.internal/api/v1/matches/submit'))
            .toBe('http://analytics.internal/api/v1/matches/submit');
        expect(resolveHalUrl('https://svc.gcp.example/submit'))
            .toBe('https://svc.gcp.example/submit');
    });

    it('GIVEN a service-relative href THEN prefixed with the roster service base', () => {
        const out = resolveHalUrl('/api/v1/rosters/r-101/lock');
        expect(out.endsWith('/api/v1/rosters/r-101/lock')).toBe(true);
        expect(out).not.toBe('/api/v1/rosters/r-101/lock'); // something was prefixed
    });
});

describe('Transfer Captain (HATEOAS UI + API 200 / 400 / 403 / 409)', () => {
    const originalFetch = globalThis.fetch;
    const originalStorage = globalThis.localStorage;

    function createMemoryStorage(initial = {}) {
        const store = new Map(Object.entries(initial));
        return {
            getItem: (k) => (store.has(k) ? store.get(k) : null),
            setItem: (k, v) => store.set(k, String(v)),
            removeItem: (k) => store.delete(k),
            clear: () => store.clear()
        };
    }

    beforeEach(() => {
        document.body.innerHTML = `
            <div id="env-mode-badge"></div>
            <div id="auth-box"></div>
            <div id="user-select"></div>
            <div id="roster-header"></div>
            <div id="roster-feedback"></div>
            <div id="agents-grid"></div>
            <div id="hateoas-actions"></div>
        `;
        Object.defineProperty(globalThis, 'localStorage', {
            configurable: true,
            value: createMemoryStorage({
                jwt_token: 'jwt-token-for-ProGamer#EUW',
                user_id: 'p-001'
            })
        });
    });

    afterEach(() => {
        globalThis.fetch = originalFetch;
        Object.defineProperty(globalThis, 'localStorage', {
            configurable: true,
            value: originalStorage
        });
        vi.restoreAllMocks();
    });

    it('GIVEN DRAFT roster WITH _links.transfer_captain THEN renders Make Captain button only for non-captain members', () => {
        const mockRoster = {
            id: 'r-101',
            captainId: 'p-001',
            mapName: 'Ascent',
            status: 'DRAFT',
            members: [
                { slot: 1, playerId: 'p-001', playerTag: 'ProGamer#EUW', agentKey: 'jett', roleType: 'CAPTAIN' },
                { slot: 2, playerId: 'p-002', playerTag: 'Tactician#UA', agentKey: 'omen', roleType: 'PLAYER' }
            ],
            _links: {
                self: { href: '/api/v1/rosters/r-101', method: 'GET' },
                transfer_captain: { href: '/api/v1/rosters/r-101/captain', method: 'PUT' }
            }
        };

        renderRosterUI(mockRoster);
        const buttons = Array.from(document.querySelectorAll('button[data-action="transfer-captain"]'));
        expect(buttons).toHaveLength(1);
        expect(buttons[0].dataset.playerId).toBe('p-002');
        expect(buttons[0].textContent.trim()).toBe('Make Captain');
    });

    it('GIVEN roster WITHOUT _links.transfer_captain THEN does NOT render Make Captain button', () => {
        const mockRoster = {
            id: 'r-101',
            captainId: 'p-001',
            mapName: 'Ascent',
            status: 'LOCKED',
            members: [
                { slot: 1, playerId: 'p-001', playerTag: 'ProGamer#EUW', agentKey: 'jett', roleType: 'CAPTAIN' },
                { slot: 2, playerId: 'p-002', playerTag: 'Tactician#UA', agentKey: 'omen', roleType: 'PLAYER' }
            ],
            _links: {
                self: { href: '/api/v1/rosters/r-101', method: 'GET' }
            }
        };

        renderRosterUI(mockRoster);
        expect(document.querySelectorAll('button[data-action="transfer-captain"]')).toHaveLength(0);
    });

    it('WHEN transferCaptain succeeds (200 OK) THEN sends PUT and executes Re-GET updating UI _links', async () => {
        const draftRoster = {
            id: 'r-101',
            captainId: 'p-001',
            mapName: 'Ascent',
            status: 'DRAFT',
            members: [
                { slot: 1, playerId: 'p-001', playerTag: 'ProGamer#EUW', agentKey: 'jett', roleType: 'CAPTAIN' },
                { slot: 2, playerId: 'p-002', playerTag: 'Tactician#UA', agentKey: 'omen', roleType: 'PLAYER' }
            ],
            _links: {
                self: { href: '/api/v1/rosters/r-101', method: 'GET' },
                transfer_captain: { href: '/api/v1/rosters/r-101/captain', method: 'PUT' },
                lock_in: { href: '/api/v1/rosters/r-101/lock', method: 'POST' }
            }
        };
        const updatedRoster = {
            id: 'r-101',
            captainId: 'p-002',
            mapName: 'Ascent',
            status: 'DRAFT',
            members: [
                { slot: 1, playerId: 'p-001', playerTag: 'ProGamer#EUW', agentKey: 'jett', roleType: 'PLAYER' },
                { slot: 2, playerId: 'p-002', playerTag: 'Tactician#UA', agentKey: 'omen', roleType: 'CAPTAIN' }
            ],
            _links: {
                self: { href: '/api/v1/rosters/r-101', method: 'GET' }
            }
        };

        renderRosterUI(draftRoster);

        const fetchMock = vi.fn()
            .mockResolvedValueOnce(new Response('', { status: 200 }))
            .mockResolvedValueOnce(new Response(JSON.stringify(updatedRoster), {
                status: 200,
                headers: { 'Content-Type': 'application/json' }
            }));
        globalThis.fetch = fetchMock;

        const outcome = await transferCaptain('p-002');

        expect(outcome).toEqual({ ok: true, status: 200 });
        expect(fetchMock).toHaveBeenCalledTimes(2);
        expect(fetchMock.mock.calls[0][0]).toContain('/api/v1/rosters/r-101/captain');
        expect(fetchMock.mock.calls[0][1].method).toBe('PUT');
        expect(JSON.parse(fetchMock.mock.calls[0][1].body)).toEqual({ newCaptainId: 'p-002' });
        expect(fetchMock.mock.calls[1][0]).toContain('/api/v1/rosters/r-101');
        // After Re-GET as p-001 (no longer captain), Make Captain and Lock In disappear
        expect(document.querySelectorAll('button[data-action="transfer-captain"]')).toHaveLength(0);
        expect(document.getElementById('lock-btn')).toBeNull();
    });

    it.each([
        [400, 'SELF_CAPTAIN_TRANSFER', 'newCaptainId must differ from the current captain ID'],
        [403, 'FORBIDDEN_NOT_CAPTAIN', 'Only roster captain (p-001) can perform this action'],
        [409, 'ROSTER_NOT_IN_DRAFT', 'Cannot transfer captain when roster status is LOCKED']
    ])('WHEN transferCaptain fails with HTTP %i (%s) THEN renders error without Re-GET', async (status, code, message) => {
        const draftRoster = {
            id: 'r-101',
            captainId: 'p-001',
            mapName: 'Ascent',
            status: 'DRAFT',
            members: [
                { slot: 1, playerId: 'p-001', playerTag: 'ProGamer#EUW', agentKey: 'jett', roleType: 'CAPTAIN' },
                { slot: 2, playerId: 'p-002', playerTag: 'Tactician#UA', agentKey: 'omen', roleType: 'PLAYER' }
            ],
            _links: {
                self: { href: '/api/v1/rosters/r-101', method: 'GET' },
                transfer_captain: { href: '/api/v1/rosters/r-101/captain', method: 'PUT' }
            }
        };
        renderRosterUI(draftRoster);

        const fetchMock = vi.fn().mockResolvedValueOnce(
            new Response(JSON.stringify({ code, message }), {
                status,
                headers: { 'Content-Type': 'application/json' }
            })
        );
        globalThis.fetch = fetchMock;

        const outcome = await transferCaptain('p-002');

        expect(outcome).toEqual({ ok: false, status, code, message });
        expect(fetchMock).toHaveBeenCalledTimes(1);
        const feedback = document.getElementById('roster-feedback').textContent;
        expect(feedback).toContain(`Transfer Captain Failed (${status})`);
        expect(feedback).toContain(message);
    });
});

describe('prewarmCloudServices (/api/v1/health)', () => {
    const originalFetch = globalThis.fetch;

    afterEach(() => {
        globalThis.fetch = originalFetch;
    });

    it('WHEN prewarmCloudServices runs THEN requests /api/v1/health endpoints', () => {
        const fetchMock = vi.fn().mockResolvedValue(new Response('{}', { status: 200 }));
        globalThis.fetch = fetchMock;

        prewarmCloudServices('http://localhost:8080', 'http://localhost:8081');

        expect(fetchMock).toHaveBeenCalledTimes(2);
        expect(fetchMock.mock.calls[0][0]).toBe('http://localhost:8080/api/v1/health');
        expect(fetchMock.mock.calls[1][0]).toBe('http://localhost:8081/api/v1/health');
    });
});
