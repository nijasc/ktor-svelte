class FakeElement {
    attributes = new Map<string, string>();
    writes: string[] = [];
    id = '';
    className = '';
    textContent = '';
    isConnected = false;
    value = '';
    defaultValue = '';
    type = 'text';

    getAttributeNames() {
        return [...this.attributes.keys()];
    }

    getAttribute(name: string) {
        return this.attributes.get(name) ?? null;
    }

    hasAttribute(name: string) {
        return this.attributes.has(name);
    }

    setAttribute(name: string, value: string) {
        this.writes.push(`set ${name}=${value}`);
        this.attributes.set(name, value);
    }

    removeAttribute(name: string) {
        this.writes.push(`remove ${name}`);
        this.attributes.delete(name);
    }

    after(other: FakeElement) {
        other.isConnected = true;
    }

    remove() {
        this.isConnected = false;
    }

    dispatchEvent() {
        return true;
    }
}

class FakeInput extends FakeElement {}
class FakeTextArea extends FakeElement {}
class FakeSelect extends FakeElement {}

Object.assign(globalThis, {
    HTMLInputElement: FakeInput,
    HTMLTextAreaElement: FakeTextArea,
    HTMLSelectElement: FakeSelect,
    document: {
        createElement: () => new FakeElement(),
        querySelectorAll: () => [],
        addEventListener: () => {},
        removeEventListener: () => {},
    },
});

const { field } = await import('./form.ts');

const email = new FakeInput();
const bounds = { required: true, maxlength: 120, type: 'email', autocomplete: 'email' };
const action = field(email as unknown as HTMLInputElement, { bounds });
const created = [...email.writes];

email.writes = [];
action.update({ bounds, errors: ['Must be a valid email address.'] });
const failing = [...email.writes];

email.writes = [];
action.update({ bounds, errors: ['Must be a valid email address.'] });
const sameError = [...email.writes];

email.writes = [];
action.update({ bounds, errors: [] });
const fixed = [...email.writes];

email.writes = [];
action.update({ bounds: { type: 'email', maxlength: 80 } });
const narrowed = [...email.writes];

console.log(
    JSON.stringify({
        created,
        failing,
        sameError,
        fixed,
        narrowed,
        attributes: Object.fromEntries(email.attributes),
    }),
);
