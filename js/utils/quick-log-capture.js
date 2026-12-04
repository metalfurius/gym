import { normalizeText, normalizeCalculationDate } from './session-calculation-inputs.js';

export const QUICK_LOG_DEFAULT_LABEL = 'Quick Log';
export const QUICK_LOG_DEFAULT_NOTE_TITLE_PREFIX = 'Nota';

export function splitQuickLogNotes(value) {
    if (Array.isArray(value)) {
        return value
            .map((entry) => normalizeText(entry))
            .filter(Boolean);
    }

    const rawText = normalizeText(value);
    if (!rawText) return [];

    return rawText
        .split(/\r?\n/)
        .map((line) => normalizeText(line))
        .filter(Boolean);
}

export function normalizeQuickLogPayload(input = {}, options = {}) {
    const now = normalizeCalculationDate(options.now);
    const label = normalizeText(input.label) || (options.defaultLabel ?? QUICK_LOG_DEFAULT_LABEL);
    const notes = splitQuickLogNotes(input.notes ?? input.notesText ?? input.exerciseNotes);
    const entryDate = normalizeCalculationDate(input.dateTime ?? input.fechaIso ?? input.fecha, now);
    const noteTitlePrefix = (options.noteTitlePrefix ?? QUICK_LOG_DEFAULT_NOTE_TITLE_PREFIX);

    if (notes.length === 0) {
        return {
            isValid: false,
            errors: ['at_least_one_note_required'],
            value: null
        };
    }

    return {
        isValid: true,
        errors: [],
        value: {
            nombreEntrenamiento: label,
            fechaIso: entryDate.toISOString(),
            ejercicios: notes.map((note, index) => ({
                nombreEjercicio: `${noteTitlePrefix} ${index + 1}`,
                tipoEjercicio: 'other',
                objetivoSets: null,
                objetivoReps: null,
                objetivoDuracion: null,
                sets: [],
                notasEjercicio: note
            })),
            quickLog: {
                source: 'quick_log',
                noteCount: notes.length,
                createdAtIso: now.toISOString()
            }
        }
    };
}

export function buildQuickLogSessionModel(userId, normalizedPayload, timestampFactory, options = {}) {
    if (!userId) {
        throw new Error('buildQuickLogSessionModel requires userId');
    }

    if (!normalizedPayload || !Array.isArray(normalizedPayload.ejercicios) || normalizedPayload.ejercicios.length === 0) {
        throw new Error('buildQuickLogSessionModel requires a normalized payload with exercises');
    }

    const entryDate = normalizeCalculationDate(normalizedPayload.fechaIso, options.now);
    const timestamp = typeof timestampFactory?.fromDate === 'function'
        ? timestampFactory.fromDate(entryDate)
        : {
            toDate: () => entryDate
        };

    return {
        fecha: timestamp,
        routineId: null,
        nombreEntrenamiento: normalizedPayload.nombreEntrenamiento || (options.defaultLabel ?? QUICK_LOG_DEFAULT_LABEL),
        userId,
        ejercicios: normalizedPayload.ejercicios,
        pesoUsuario: null,
        quickLog: normalizedPayload.quickLog || {
            source: 'quick_log',
            noteCount: normalizedPayload.ejercicios.length
        }
    };
}

export function toDatetimeLocalValue(value) {
    const date = normalizeCalculationDate(value);
    const year = date.getFullYear();
    const month = String(date.getMonth() + 1).padStart(2, '0');
    const day = String(date.getDate()).padStart(2, '0');
    const hours = String(date.getHours()).padStart(2, '0');
    const minutes = String(date.getMinutes()).padStart(2, '0');

    return `${year}-${month}-${day}T${hours}:${minutes}`;
}
