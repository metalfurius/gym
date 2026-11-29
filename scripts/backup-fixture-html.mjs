import { parse, parseFragment, serialize } from 'parse5';

const FIXTURE_ORIGIN = 'http://fixture.invalid';

// Transform the trusted application document for the offline browser fixture.
// This is structural resource selection, not a sanitizer for untrusted HTML.
export function buildBackupFixtureHtml(html, headMarkup, bodyMarkup) {
    const document = parse(html);
    const retain = node => {
        const attribute = node.tagName === 'script' ? 'src' : node.tagName === 'link' ? 'href' : null;
        const value = attribute && node.attrs?.find(item => item.name === attribute)?.value;
        if (value === undefined || value === null) return true;
        try { return new URL(value, FIXTURE_ORIGIN).origin === FIXTURE_ORIGIN; }
        catch { return false; }
    };
    const visit = node => {
        if (node.childNodes) {
            node.childNodes = node.childNodes.filter(retain);
            for (const child of node.childNodes) visit(child);
        }
        if (node.content) visit(node.content);
    };
    visit(document);
    const root = document.childNodes.find(node => node.tagName === 'html');
    const append = (parent, markup) => {
        for (const node of parseFragment(markup).childNodes) {
            node.parentNode = parent;
            parent.childNodes.push(node);
        }
    };
    append(root.childNodes.find(node => node.tagName === 'head'), headMarkup);
    append(root.childNodes.find(node => node.tagName === 'body'), bodyMarkup);
    return serialize(document);
}
