// JSON values embedded in generated browser expressions. Escape HTML delimiters
// and line separators as well, so the literal stays safe if reused in a script.
export function javascriptLiteral(value) {
    const json = JSON.stringify(value);
    if (typeof json !== 'string') throw new TypeError('A JSON-serializable value is required');
    const escapes = { '<': '\\u003c', '>': '\\u003e', '&': '\\u0026', '\u2028': '\\u2028', '\u2029': '\\u2029' };
    return json.replace(/[<>&\u2028\u2029]/g, character => escapes[character]);
}
