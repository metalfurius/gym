// The phone talks to the local emulators through this distance: every chunk it
// sends waits DELAY ms, as over a real network. Nothing else is changed.
import net from 'node:net';
const delay = Number(process.env.GYM_REHEARSAL_DELAY_MS);
if (!Number.isInteger(delay) || delay < 0 || delay > 5000) throw new Error('Delay required');
for (const [from, to] of [[18189, 8189], [19099, 9099]])
    net.createServer(phone => {
        const server = net.connect(to, '127.0.0.1');
        phone.on('data', chunk => setTimeout(() => server.destroyed || server.write(chunk), delay));
        phone.on('end', () => setTimeout(() => server.end(), delay));
        server.on('data', chunk => phone.destroyed || phone.write(chunk));
        server.on('end', () => phone.end());
        for (const [one, other] of [[phone, server], [server, phone]]) one.on('error', () => other.destroy());
    }).listen(from, '127.0.0.1');
console.log(`== FACT server distance ${delay} ms per request part`);
