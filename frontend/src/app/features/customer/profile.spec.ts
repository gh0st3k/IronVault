import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatDialogHarness } from '@angular/material/dialog/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatSnackBarHarness } from '@angular/material/snack-bar/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { logInAs } from '../../../testing/log-in';
import { Session } from '../../core/auth/session';
import { CustomerDetail } from './models';
import { Profile } from './profile';

@Component({ template: '<h1>Log in</h1>' })
class Login {}

const DETAIL: CustomerDetail = {
  id: 42,
  documentType: 'DNI',
  documentCountry: 'ES',
  documentNumber: '12345678Z',
  firstName: 'Ana',
  firstSurname: 'Souto',
  secondSurname: 'Pena',
  birthDate: '1990-05-17',
  email: 'ana@example.com',
  phone: '+34 600 000 000',
  address: 'Rúa do Vilar 1, Santiago',
  closedAt: null,
};

const CONFLICT = { status: 409, statusText: 'Conflict' };
const NO_CONTENT = { status: 204, statusText: 'No Content' };

describe('Profile', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let loader: HarnessLoader;
  let screen: HarnessLoader;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'profile', component: Profile },
          { path: 'login', component: Login },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    await logInAs(['CUSTOMER']);
    harness = await RouterTestingHarness.create('/profile');
    loader = TestbedHarnessEnvironment.loader(harness.fixture);
    screen = TestbedHarnessEnvironment.documentRootLoader(harness.fixture);
  });

  afterEach(() => backend.verify());

  function page(): HTMLElement {
    return harness.fixture.nativeElement;
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    TestBed.tick();
  }

  // Answers the read of the record, once the resource has had a tick to send it
  async function answer(
    body: object,
    init?: { status: number; statusText: string },
  ): Promise<void> {
    await settle();
    backend.expectOne('/api/customers/42').flush(body, init);
    await settle();
    await harness.fixture.whenStable();
  }

  async function field(name: 'email' | 'phone' | 'address'): Promise<MatInputHarness> {
    return loader.getHarness(MatInputHarness.with({ selector: `.${name}` }));
  }

  async function save(): Promise<void> {
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Save changes' }))).click();
  }

  it('shows a progress bar while the record loads', async () => {
    await settle();

    expect(page().querySelector('mat-progress-bar')).not.toBeNull();
    backend.expectOne('/api/customers/42');
  });

  it('shows the name, the document and the birth date of the customer', async () => {
    await answer(DETAIL);

    const text = page().querySelector('.personal')?.textContent ?? '';
    expect(text).toContain('Ana Souto Pena');
    expect(text).toContain('DNI');
    expect(text).toContain('12345678Z');
    expect(text).toContain('May 17, 1990');
  });

  it('leaves out the second surname when there is none', async () => {
    await answer({ ...DETAIL, secondSurname: null });

    expect(page().querySelector('.personal')?.textContent).toContain('Ana Souto');
    expect(page().querySelector('.personal')?.textContent).not.toContain('null');
  });

  it('names a passport by the word, not by the code of the API', async () => {
    await answer({
      ...DETAIL,
      documentType: 'PASSPORT',
      documentCountry: 'PT',
      documentNumber: 'X1234567',
    });

    const text = page().querySelector('.personal')?.textContent ?? '';
    expect(text).toContain('Passport X1234567');
    expect(text).not.toContain('PASSPORT');
  });

  it('starts the form with the email, the phone and the address of the record', async () => {
    await answer(DETAIL);

    expect(await (await field('email')).getValue()).toBe('ana@example.com');
    expect(await (await field('phone')).getValue()).toBe('+34 600 000 000');
    expect(await (await field('address')).getValue()).toBe('Rúa do Vilar 1, Santiago');
  });

  it('shows the problem the API answers when the record cannot be read, and tries again', async () => {
    await answer(
      { title: 'Forbidden', status: 403, detail: 'You may not access this resource' },
      { status: 403, statusText: 'Forbidden' },
    );

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'You may not access this resource',
    );
    page().querySelector<HTMLButtonElement>('[role="alert"] button')!.click();
    await answer(DETAIL);
    expect(await (await field('email')).getValue()).toBe('ana@example.com');
  });

  describe('editing the contact details', () => {
    beforeEach(() => answer(DETAIL));

    it('cannot save while nothing has changed', async () => {
      const button = await loader.getHarness(MatButtonHarness.with({ text: 'Save changes' }));

      expect(await button.isDisabled()).toBe(true);
    });

    it('sends a test and a replace for each field that changed, and only those', async () => {
      await (await field('email')).setValue('ana.new@example.com');
      await (await field('address')).setValue('Praza 2');

      await save();

      const request = backend.expectOne('/api/customers/42');
      expect(request.request.method).toBe('PATCH');
      expect(request.request.headers.get('Content-Type')).toBe('application/json-patch+json');
      expect(request.request.body).toEqual([
        { op: 'test', path: '/email', value: 'ana@example.com' },
        { op: 'replace', path: '/email', value: 'ana.new@example.com' },
        { op: 'test', path: '/address', value: 'Rúa do Vilar 1, Santiago' },
        { op: 'replace', path: '/address', value: 'Praza 2' },
      ]);
      request.flush(null, NO_CONTENT);
      await answer({ ...DETAIL, email: 'ana.new@example.com', address: 'Praza 2' });
    });

    it('says Profile saved and shows what the API has now, after a 204', async () => {
      await (await field('phone')).setValue('+34 611 111 111');

      await save();
      backend.expectOne('/api/customers/42').flush(null, NO_CONTENT);
      await answer({ ...DETAIL, phone: '+34 611 111 111' });

      const snackBar = await screen.getHarness(MatSnackBarHarness);
      expect(await snackBar.getMessage()).toBe('Profile saved');
      expect(await (await field('phone')).getValue()).toBe('+34 611 111 111');
    });

    it('gives the session the new email, so the user menu shows it', async () => {
      await (await field('email')).setValue('Ana.New@Example.com');

      await save();
      backend.expectOne('/api/customers/42').flush(null, NO_CONTENT);
      await answer({ ...DETAIL, email: 'ana.new@example.com' });

      expect(TestBed.inject(Session).email()).toBe('ana.new@example.com');
    });

    it('leaves the email of the session alone when only the phone changed', async () => {
      await (await field('phone')).setValue('+34 611 111 111');

      await save();
      backend.expectOne('/api/customers/42').flush(null, NO_CONTENT);
      await answer({ ...DETAIL, phone: '+34 611 111 111' });

      expect(TestBed.inject(Session).email()).toBe('ana@example.com');
    });

    it('keeps Save disabled, and sends nothing, until the record is read again after a 204', async () => {
      await (await field('phone')).setValue('+34 611 111 111');

      await save();
      backend.expectOne('/api/customers/42').flush(null, NO_CONTENT);
      await settle();

      // The record is being read again: the typed phone still differs from the old baseline, and a
      // second submit now would test against the old value and get a false conflict
      const button = page().querySelector<HTMLButtonElement>('button[type="submit"]')!;
      expect(button.disabled).toBe(true);
      page().querySelector('form')!.dispatchEvent(new Event('submit', { cancelable: true }));
      await settle();
      const reading = backend.expectOne('/api/customers/42');
      expect(reading.request.method).toBe('GET');
      reading.flush({ ...DETAIL, phone: '+34 611 111 111' });
      await settle();
      await harness.fixture.whenStable();
      expect(button.disabled).toBe(true);
    });

    it('keeps the page and shows the error beside the form when the record cannot be read again', async () => {
      await (await field('phone')).setValue('+34 611 111 111');

      await save();
      backend.expectOne('/api/customers/42').flush(null, NO_CONTENT);
      await answer(
        { title: 'Server error', status: 500, detail: 'The profile is not available' },
        { status: 500, statusText: 'Server Error' },
      );

      expect(page().querySelector('.personal')?.textContent).toContain('Ana Souto Pena');
      expect(await (await field('phone')).getValue()).toBe('+34 611 111 111');
      expect(page().querySelector('form [role="alert"]')?.textContent).toContain(
        'The profile is not available',
      );
      // Trying again reads the record and clears the error
      page().querySelector<HTMLButtonElement>('form [role="alert"] button')!.click();
      await answer({ ...DETAIL, phone: '+34 611 111 111' });
      expect(page().querySelector('form [role="alert"]')).toBeNull();
    });

    it('disables the button and says it is saving while the request runs', async () => {
      await (await field('phone')).setValue('+34 611 111 111');

      await save();

      const button = await loader.getHarness(MatButtonHarness.with({ text: 'Saving' }));
      expect(await button.isDisabled()).toBe(true);
      backend.expectOne('/api/customers/42').flush(null, NO_CONTENT);
      await answer({ ...DETAIL, phone: '+34 611 111 111' });
    });

    it('accepts an email with spaces around it, and sends it trimmed', async () => {
      await (await field('email')).setValue('  ana.new@example.com ');

      await save();

      const request = backend.expectOne('/api/customers/42');
      expect(request.request.body).toEqual([
        { op: 'test', path: '/email', value: 'ana@example.com' },
        { op: 'replace', path: '/email', value: 'ana.new@example.com' },
      ]);
      request.flush(null, NO_CONTENT);
      await answer({ ...DETAIL, email: 'ana.new@example.com' });
    });

    it('does not send an email that is not an email, or a field left empty', async () => {
      await (await field('email')).setValue('not-an-email');
      await (await field('phone')).setValue('   ');

      await save();

      backend.expectNone('/api/customers/42');
      const errors = Array.from(page().querySelectorAll('mat-error')).map((e) => e.textContent);
      expect(errors.join(' ')).toContain('Enter an email such as ana@example.com.');
      expect(errors.join(' ')).toContain('Enter your phone number.');
    });

    it('says the profile changed meanwhile and loads it again, when a test fails', async () => {
      await (await field('phone')).setValue('+34 611 111 111');

      await save();
      backend
        .expectOne('/api/customers/42')
        .flush(
          { title: 'Conflict', status: 409, detail: 'The value at /phone is not the expected one' },
          CONFLICT,
        );
      await answer({ ...DETAIL, phone: '+34 622 222 222' });

      expect(page().querySelector('[role="alert"]')?.textContent).toContain(
        'Your profile changed meanwhile; it has been loaded again',
      );
      expect(await (await field('phone')).getValue()).toBe('+34 622 222 222');
    });

    it('puts an email that belongs to another customer under the email field', async () => {
      await (await field('email')).setValue('taken@example.com');

      // The focus is elsewhere when the refusal comes back
      page().querySelector<HTMLElement>('input.phone')!.focus();
      await save();
      backend
        .expectOne('/api/customers/42')
        .flush(
          { title: 'Conflict', status: 409, detail: 'A customer with this email already exists' },
          CONFLICT,
        );
      await settle();
      await harness.fixture.whenStable();

      const emailField = page().querySelector('mat-form-field:has(.email)');
      expect(emailField?.querySelector('mat-error')?.textContent).toContain(
        'A customer with this email already exists',
      );
      // Nothing was lost: the typed value stays, and the record is not read again
      expect(await (await field('email')).getValue()).toBe('taken@example.com');
      expect(document.activeElement).toBe(page().querySelector('input.email'));
    });

    it('puts the unique-constraint conflict of a race under the email field when the email was sent', async () => {
      await (await field('email')).setValue('taken@example.com');

      // The focus is elsewhere when the refusal comes back
      page().querySelector<HTMLElement>('input.phone')!.focus();
      await save();
      backend.expectOne('/api/customers/42').flush(
        {
          title: 'Conflict',
          status: 409,
          detail: 'The request conflicts with the data already stored',
        },
        CONFLICT,
      );
      await settle();
      await harness.fixture.whenStable();

      const emailField = page().querySelector('mat-form-field:has(.email)');
      expect(emailField?.querySelector('mat-error')?.textContent).toContain(
        'The request conflicts with the data already stored',
      );
      expect(document.activeElement).toBe(page().querySelector('input.email'));
      expect(page().querySelector('form > [role="alert"]')).toBeNull();
    });

    it('shows that same conflict on top of the form when the email was not sent', async () => {
      await (await field('phone')).setValue('+34 611 111 111');

      await save();
      backend.expectOne('/api/customers/42').flush(
        {
          title: 'Conflict',
          status: 409,
          detail: 'The request conflicts with the data already stored',
        },
        CONFLICT,
      );
      await settle();
      await harness.fixture.whenStable();

      expect(page().querySelector('form > [role="alert"]')?.textContent).toContain(
        'The request conflicts with the data already stored',
      );
      expect(page().querySelector('mat-form-field:has(.email) mat-error')?.textContent ?? '').toBe('');
    });

    it('focuses the email field when a 422 names it', async () => {
      await (await field('email')).setValue('ana.new@example.com');

      // The focus is elsewhere when the refusal comes back
      page().querySelector<HTMLElement>('input.phone')!.focus();
      await save();
      backend.expectOne('/api/customers/42').flush(
        {
          title: 'Invalid patch',
          status: 422,
          detail: 'The patch would leave the contact data invalid',
          errors: { email: 'Email must be well-formed' },
        },
        { status: 422, statusText: 'Unprocessable Entity' },
      );
      await settle();
      await harness.fixture.whenStable();

      expect(document.activeElement).toBe(page().querySelector('input.email'));
    });

    it('shows the detail of any other refusal on top of the form', async () => {
      await (await field('phone')).setValue('+34 611 111 111');

      await save();
      backend
        .expectOne('/api/customers/42')
        .flush(
          { title: 'Business rule violated', status: 409, detail: 'Customer 42 is closed' },
          CONFLICT,
        );
      await settle();
      await harness.fixture.whenStable();

      expect(page().querySelector('[role="alert"]')?.textContent).toContain(
        'Customer 42 is closed',
      );
    });

    it('puts the fields a 422 names under them', async () => {
      await (await field('phone')).setValue('+34 611 111 111');

      await save();
      backend.expectOne('/api/customers/42').flush(
        {
          title: 'Invalid patch',
          status: 422,
          detail: 'The patch would leave the contact data invalid',
          errors: { phone: 'Phone number must be at most 50 characters' },
        },
        { status: 422, statusText: 'Unprocessable Entity' },
      );
      await settle();
      await harness.fixture.whenStable();

      const phoneField = page().querySelector('mat-form-field:has(.phone)');
      expect(phoneField?.querySelector('mat-error')?.textContent).toContain(
        'Phone number must be at most 50 characters',
      );
    });
  });

  describe('closing the customer profile', () => {
    beforeEach(() => answer(DETAIL));

    async function pressClose(): Promise<MatDialogHarness> {
      await (
        await loader.getHarness(MatButtonHarness.with({ text: 'Close my customer profile' }))
      ).click();
      return screen.getHarness(MatDialogHarness);
    }

    async function confirm(dialog: MatDialogHarness): Promise<void> {
      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Close my profile' }))).click();
    }

    it('asks first, saying every account must be closed and that it cannot be undone', async () => {
      const dialog = await pressClose();

      const text = await (await dialog.host()).text();
      expect(text).toMatch(/every account/i);
      expect(text).toContain('cannot be undone');
      backend.expectNone('/api/customers/42');
    });

    it('sends nothing when the customer keeps the profile', async () => {
      const dialog = await pressClose();

      await (await dialog.getHarness(MatButtonHarness.with({ text: 'Cancel' }))).click();

      backend.expectNone('/api/customers/42');
      expect(TestBed.inject(Session).loggedIn()).toBe(true);
    });

    it('closes it, logs out through the session and goes to the login page with a notice', async () => {
      const dialog = await pressClose();

      await confirm(dialog);
      const request = backend.expectOne('/api/customers/42');
      expect(request.request.method).toBe('DELETE');
      request.flush(null, NO_CONTENT);
      await settle();
      backend.expectOne('/api/auth/logout').flush(null, NO_CONTENT);
      await settle();
      await harness.fixture.whenStable();

      expect(TestBed.inject(Session).loggedIn()).toBe(false);
      expect(TestBed.inject(Router).url).toBe('/login');
      expect(TestBed.inject(Session).notice()).toBe('Your customer profile is closed.');
    });

    it('shows why the API refuses, and stays logged in', async () => {
      const dialog = await pressClose();

      await confirm(dialog);
      backend.expectOne('/api/customers/42').flush(
        {
          title: 'Business rule violated',
          status: 409,
          detail: 'Customer 42 still has open accounts',
        },
        CONFLICT,
      );
      await settle();
      await harness.fixture.whenStable();

      expect(page().querySelector('.danger [role="alert"]')?.textContent).toContain(
        'Customer 42 still has open accounts',
      );
      expect(TestBed.inject(Session).loggedIn()).toBe(true);
      expect(TestBed.inject(Router).url).toBe('/profile');
    });

    it('disables the button while the request runs', async () => {
      const dialog = await pressClose();

      await confirm(dialog);

      const button = await loader.getHarness(
        MatButtonHarness.with({ text: 'Close my customer profile' }),
      );
      expect(await button.isDisabled()).toBe(true);
      backend.expectOne('/api/customers/42').flush(null, NO_CONTENT);
      await settle();
      backend.expectOne('/api/auth/logout').flush(null, NO_CONTENT);
      await settle();
    });
  });
});
