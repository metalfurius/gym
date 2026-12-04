import { logger } from './logger.js';

// Conditional loading of firebase diagnostics
let diagnosticsLoaded = false;
export async function loadFirebaseDiagnostics() {
    if (diagnosticsLoaded) return;
    try {
        await import('../firebase-diagnostics.js');
        diagnosticsLoaded = true;
        logger.info('Firebase diagnostics loaded due to connection issues');
    } catch (error) {
        logger.warn('Could not load firebase diagnostics:', error);
    }
}
