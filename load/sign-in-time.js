import http from 'k6/http';
import { check } from 'k6';

// The address of the deployed application comes from outside: the script holds no address of its own.
const BASE_URL = __ENV.ILP_BASE_URL;

// How many requests of each kind are measured.
const ROUNDS = 5;

// A refused sign-in is the expected answer here, so k6 must not count it as a failed request.
http.setResponseCallback(http.expectedStatuses(200, 401));

export const options = {
    // The waking requests may wait up to 540 seconds together, and k6 gives the whole setup only 60 unless told otherwise.
    setupTimeout: '570s',
    // One visitor, one after another: the time of one sign-in is measured, not the work under load.
    vus: 1,
    iterations: 1,
    thresholds: {
        // An answer of another kind than the expected one means that the run has measured something else.
        checks: ['rate==1'],
    },
};

// A body that is not JSON is wrong content, not a reason to stop the script with a parsing error.
function bodyOf(response) {
    try {
        const body = response.json();
        return body === undefined ? null : body;
    } catch (e) {
        return null;
    }
}

function median(values) {
    const sorted = values.slice().sort((a, b) => a - b);
    return sorted[Math.floor(sorted.length / 2)];
}

// After a restart nothing in the service is warm yet, and the database falls asleep without requests: the health check wakes it.
export function setup() {
    if (!BASE_URL) {
        throw new Error('Set ILP_BASE_URL to the address of the deployed application');
    }
    const health = http.get(`${BASE_URL}/actuator/health`, { timeout: '300s', tags: { name: 'wake-up' } });
    const state = bodyOf(health);
    if (health.status !== 200 || state === null || state.status !== 'UP') {
        throw new Error(`The application did not wake up: status ${health.status}, and the health check must say UP`);
    }
    console.log(`waking request for the health check: ${Math.round(health.timings.duration)} ms`);

    // The first request for a list runs its code for the first time after a start; three more let the application settle.
    for (let i = 0; i < 4; i++) {
        const languages = http.get(`${BASE_URL}/api/v1/languages`, { timeout: '60s', tags: { name: 'wake-up' } });
        if (languages.status !== 200) {
            throw new Error(`The list of languages did not answer: status ${languages.status}`);
        }
    }
}

export default function () {
    console.log(`run started at ${new Date().toISOString()}`);

    const simple = [];
    for (let i = 0; i < ROUNDS; i++) {
        const languages = http.get(`${BASE_URL}/api/v1/languages`, { tags: { name: 'languages' } });
        check(languages, { 'the list of languages answers 200': (r) => r.status === 200 });
        simple.push(languages.timings.duration);
        console.log(`simple request ${i + 1}: ${Math.round(languages.timings.duration)} ms`);
    }

    const signIns = [];
    const run = Date.now();
    for (let i = 0; i < ROUNDS; i++) {
        // The server gives the anti-forgery token in a cookie; a changing request returns its value in a header.
        const cookies = http.cookieJar().cookiesForURL(`${BASE_URL}/`);
        const token = cookies['XSRF-TOKEN'] ? cookies['XSRF-TOKEN'][0] : null;
        if (!token) {
            throw new Error('The server gave no XSRF-TOKEN cookie, so a sign-in cannot be sent');
        }
        // An address nobody has registered, a new one each time: no address collects attempts in a row, so no pause is met.
        const form = JSON.stringify({
            email: `sign-in-time-${run}-${i}@example.com`,
            password: 'a password that fits no account',
        });
        const signIn = http.post(`${BASE_URL}/api/v1/sessions`, form, {
            headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': token },
            tags: { name: 'failed-sign-in' },
        });
        const answer = bodyOf(signIn);
        check(signIn, {
            'the sign-in is refused as a wrong address or password': (r) =>
                r.status === 401 && answer !== null && answer.code === 'auth.invalid-credentials',
        });
        signIns.push(signIn.timings.duration);
        const code = answer === null ? 'no code' : answer.code;
        console.log(`failed sign-in ${i + 1}: ${Math.round(signIn.timings.duration)} ms, status ${signIn.status}, ${code}`);
    }

    const simpleMedian = median(simple);
    const signInMedian = median(signIns);
    console.log(`median of the simple requests: ${Math.round(simpleMedian)} ms`);
    console.log(`median of the failed sign-ins: ${Math.round(signInMedian)} ms`);
    // The check of the password is what a sign-in adds to a simple request; the way through the internet is in both.
    console.log(`estimate of the password check: ${Math.round(signInMedian - simpleMedian)} ms`);
}
