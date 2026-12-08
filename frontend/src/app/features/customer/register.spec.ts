import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MatButtonToggleGroupHarness } from '@angular/material/button-toggle/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatFormFieldHarness } from '@angular/material/form-field/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { fakeJwt } from '../../../testing/fake-jwt';
import { Session } from '../../core/auth/session';
import { Register } from './register';

@Component({ template: '<h1>Elsewhere</h1>' })
class Elsewhere {}

describe('Register', () => {
  let harness: RouterTestingHarness;
  let backend: HttpTestingController;
  let loader: HarnessLoader;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'register', component: Register },
          { path: 'accounts', component: Elsewhere },
          { path: 'login', component: Elsewhere },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: MATERIAL_ANIMATIONS, useValue: { animationsDisabled: true } },
      ],
    });
    backend = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create('/register');
    loader = TestbedHarnessEnvironment.loader(harness.fixture);
  });

  afterEach(() => backend.verify());

  function page(): HTMLElement {
    return harness.fixture.nativeElement;
  }

  function stepTitle(): string {
    return page().querySelector('.step-title')?.textContent?.trim() ?? '';
  }

  async function field(label: string): Promise<MatFormFieldHarness> {
    return loader.getHarness(MatFormFieldHarness.with({ floatingLabelText: label }));
  }

  async function type(label: string, value: string): Promise<void> {
    await ((await (await field(label)).getControl()) as MatInputHarness).setValue(value);
  }

  async function press(text: string): Promise<void> {
    await (await loader.getHarness(MatButtonHarness.with({ text }))).click();
  }

  // The Edit buttons of the review all read "Edit"; their labels say which step each one opens
  async function edit(step: string): Promise<void> {
    const selector = `[aria-label="Edit ${step}"]`;
    await (await loader.getHarness(MatButtonHarness.with({ selector }))).click();
  }

  async function chooseDocument(type: 'DNI' | 'NIE' | 'Passport'): Promise<void> {
    const group = await loader.getHarness(MatButtonToggleGroupHarness);
    await (await group.getToggles({ text: type }))[0].check();
  }

  // Each step and the labels of its fields, in order. Continue goes on only when the step is valid
  const STEPS: readonly (readonly string[])[] = [
    ['Issuing country', 'Document number'],
    ['First name', 'First surname', 'Second surname (optional)', 'Date of birth'],
    ['Email', 'Phone', 'Address'],
    ['Password', 'Repeat the password'],
  ];

  // Fills in a passport holder step by step, as a visitor would, and stops at the first step that
  // refuses to go on; the review is reached when every step is valid
  async function fillIn(
    changes: Record<string, string> = {},
    document: 'DNI' | 'NIE' | 'Passport' = 'Passport',
  ): Promise<void> {
    const values: Record<string, string> = {
      'Issuing country': 'pt',
      'Document number': ' P1234567 ',
      'First name': 'Ana',
      'First surname': 'Souto',
      'Second surname (optional)': '',
      'Date of birth': '1990-05-17',
      Email: ' ana@example.com ',
      Phone: '+34 600 000 000',
      Address: 'Rúa do Vilar 1, Santiago',
      Password: 'CorrectHorse42!',
      'Repeat the password': 'CorrectHorse42!',
      ...changes,
    };
    await chooseDocument(document);
    for (const labels of STEPS) {
      for (const label of labels) {
        // Only a passport asks for its country
        if (label !== 'Issuing country' || document === 'Passport') {
          await type(label, values[label]);
        }
      }
      const before = stepTitle();
      await press('Continue');
      if (stepTitle() === before) {
        return;
      }
    }
  }

  async function createAccount(): Promise<void> {
    await press('Create account');
  }

  async function settle(): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve));
    await harness.fixture.whenStable();
  }

  it('sends every field as the API expects it, then logs in and opens the accounts', async () => {
    await fillIn();

    await createAccount();
    const register = backend.expectOne('/api/customers');
    expect(register.request.body).toEqual({
      documentType: 'PASSPORT',
      documentCountry: 'PT',
      documentNumber: 'P1234567',
      password: 'CorrectHorse42!',
      confirmPassword: 'CorrectHorse42!',
      firstName: 'Ana',
      firstSurname: 'Souto',
      email: 'ana@example.com',
      phone: '+34 600 000 000',
      address: 'Rúa do Vilar 1, Santiago',
      birthDate: '1990-05-17',
    });
    register.flush(
      { id: 7, firstName: 'Ana', closedAt: null },
      { status: 201, statusText: 'Created' },
    );
    await settle();
    const login = backend.expectOne('/api/auth/login');
    expect(login.request.body).toEqual({ email: 'ana@example.com', password: 'CorrectHorse42!' });
    login.flush({
      accessToken: fakeJwt({ sub: '7', roles: ['CUSTOMER'], exp: 1_900_000_000 }),
      tokenType: 'Bearer',
      expiresIn: 900,
    });
    await settle();

    expect(TestBed.inject(Session).loggedIn()).toBe(true);
    expect(TestBed.inject(Router).url).toBe('/accounts');
  });

  it('sends the visitor to log in, saying the account exists, when the login after it fails', async () => {
    await fillIn();

    await createAccount();
    backend
      .expectOne('/api/customers')
      .flush({ id: 7, firstName: 'Ana', closedAt: null }, { status: 201, statusText: 'Created' });
    await settle();
    backend
      .expectOne('/api/auth/login')
      .flush(
        { title: 'Internal Server Error', status: 500 },
        { status: 500, statusText: 'Internal Server Error' },
      );
    await settle();

    expect(TestBed.inject(Router).url).toBe('/login');
    expect(TestBed.inject(Session).notice()).toBe('Your account was created. Log in to continue.');
    expect(TestBed.inject(Session).loggedIn()).toBe(false);
  });

  it('sends the second surname when there is one', async () => {
    await fillIn({ 'Second surname (optional)': ' Varela ' });

    await createAccount();
    const register = backend.expectOne('/api/customers');
    expect(register.request.body.secondSurname).toBe('Varela');
    register.flush(
      { title: 'Conflict', status: 409, detail: 'A customer with this email already exists' },
      { status: 409, statusText: 'Conflict' },
    );
  });

  it('sends ES as the country of a DNI, which only asks for its number', async () => {
    expect(
      await loader.getHarnessOrNull(
        MatFormFieldHarness.with({ floatingLabelText: 'Issuing country' }),
      ),
    ).toBeNull();

    await fillIn({ 'Document number': '12345678Z' }, 'DNI');
    await createAccount();

    const register = backend.expectOne('/api/customers');
    expect(register.request.body.documentType).toBe('DNI');
    expect(register.request.body.documentCountry).toBe('ES');
    register.flush(
      { title: 'Conflict', status: 409, detail: 'A customer with this email already exists' },
      { status: 409, statusText: 'Conflict' },
    );
    await settle();
  });

  it('says what the chosen document is under the segments', async () => {
    const hint = () => page().querySelector('.choice-hint')?.textContent?.trim();
    expect(hint()).toBe('Spanish identity card');

    await chooseDocument('Passport');

    expect(hint()).toBe('Issued by any country');
  });

  it('says how far along the visitor is and moves the focus to each new step', async () => {
    expect(page().querySelector('.count')?.textContent?.trim()).toBe('Step 1 of 5');
    await chooseDocument('DNI');
    await type('Document number', '12345678Z');

    await press('Continue');

    expect(stepTitle()).toBe('About you');
    expect(page().querySelector('.count')?.textContent?.trim()).toBe('Step 2 of 5');
    expect(document.activeElement).toBe(page().querySelector('.step-title'));
  });

  it('goes back a step with Back, keeping what was typed', async () => {
    await chooseDocument('DNI');
    await type('Document number', '12345678Z');
    await press('Continue');

    await press('Back');

    expect(stepTitle()).toBe('Your identity document');
    expect(
      await ((await (await field('Document number')).getControl()) as MatInputHarness).getValue(),
    ).toBe('12345678Z');
    expect(document.activeElement).toBe(page().querySelector('.step-title'));
  });

  it('reads every detail back before sending, and returns there after a change', async () => {
    await fillIn({ 'Second surname (optional)': 'Varela' });

    expect(stepTitle()).toBe('Check your details');
    const review = page().querySelector('.review')?.textContent ?? '';
    for (const text of ['Passport', 'PT', 'P1234567', 'Ana Souto Varela', 'May 17, 1990']) {
      expect(review).toContain(text);
    }
    expect(review).toContain('ana@example.com');
    expect(review).not.toContain('CorrectHorse42!');

    await edit('contact');
    expect(stepTitle()).toBe('How we reach you');
    await type('Phone', '+34 611 111 111');
    await press('Continue');

    expect(stepTitle()).toBe('Check your details');
    expect(page().querySelector('.review')?.textContent).toContain('+34 611 111 111');
    backend.expectNone('/api/customers');
  });

  it('lists on top of the step what stops it, and moves the focus there', async () => {
    await press('Continue');

    expect(stepTitle()).toBe('Your identity document');
    const summary = page().querySelector<HTMLElement>('iv-error-summary [role="group"]')!;
    expect(summary.textContent).toContain('Enter the number of the document.');
    expect(document.activeElement).toBe(summary);
    expect(await (await field('Document number')).getTextErrors()).toEqual([
      'Enter the number of the document.',
    ]);
  });

  it('refuses passwords that do not match before sending anything', async () => {
    await fillIn({ 'Repeat the password': 'CorrectHorse43!' });

    expect(stepTitle()).toBe('Choose a password');
    backend.expectNone('/api/customers');
    expect(await (await field('Repeat the password')).getTextErrors()).toEqual([
      'The passwords do not match.',
    ]);
  });

  it.each([
    ['Issuing country', 'ESP', 'Use the 2 letters of the country, such as ES.'],
    ['Password', 'short', 'Use 8 to 128 characters.'],
    ['Email', 'ana.example.com', 'Enter an email such as ana@example.com.'],
    ['Date of birth', '2999-01-01', 'Enter a date in the past.'],
    ['Date of birth', '2020-01-01', 'You must be 18 or older to open an account.'],
  ])('checks the %s like the API before going on', async (label, value, message) => {
    await fillIn({ [label]: value });

    expect(stepTitle()).not.toBe('Check your details');
    backend.expectNone('/api/customers');
    expect(await (await field(label)).getTextErrors()).toEqual([message]);
  });

  it.each([
    ['Issuing country', 'Enter the country of the document.'],
    ['Document number', 'Enter the number of the document.'],
    ['First name', 'Enter your first name.'],
    ['First surname', 'Enter your first surname.'],
    ['Email', 'Enter your email.'],
    ['Phone', 'Enter your phone number.'],
    ['Address', 'Enter your address.'],
  ])('refuses a %s of only spaces, which the API would get empty', async (label, message) => {
    await fillIn({ [label]: '   ' });

    backend.expectNone('/api/customers');
    expect((await (await field(label)).getTextErrors())[0]).toBe(message);
  });

  it('refuses a password of only spaces, as the API does', async () => {
    await fillIn({ Password: '         ', 'Repeat the password': '         ' });

    backend.expectNone('/api/customers');
    expect(await (await field('Password')).getTextErrors()).toEqual(['Choose a password.']);
  });

  it('leaves the second surname optional', async () => {
    await fillIn();

    expect(stepTitle()).toBe('Check your details');
  });

  it('puts each field the API refuses under that field, on its step, with the detail on top', async () => {
    await fillIn({ 'Document number': 'X1' });

    await createAccount();
    backend.expectOne('/api/customers').flush(
      {
        title: 'Bad Request',
        status: 400,
        detail: 'Some fields are not valid',
        errors: {
          documentNumber: 'Document number is not valid for a passport',
          phone: 'Phone number must be at most 50 characters',
          notAField: 'Ignored',
        },
      },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();

    expect(stepTitle()).toBe('Your identity document');
    const alert = page().querySelector<HTMLElement>('[role="alert"]')!;
    expect(alert.textContent).toContain('Some fields are not valid');
    expect(document.activeElement).toBe(alert);
    expect(await (await field('Document number')).getTextErrors()).toEqual([
      'Document number is not valid for a passport',
    ]);

    await type('Document number', 'P7654321');
    await press('Continue');
    await press('Continue');
    expect(stepTitle()).toBe('How we reach you');
    expect(await (await field('Phone')).getTextErrors()).toEqual([
      'Phone number must be at most 50 characters',
    ]);
    expect(await (await field('Email')).getTextErrors()).toEqual([]);
  });

  it('shows what the API says about the document type under its segments', async () => {
    await fillIn();

    await createAccount();
    backend.expectOne('/api/customers').flush(
      {
        title: 'Bad Request',
        status: 400,
        detail: 'Some fields are not valid',
        errors: { documentType: 'Document type is required' },
      },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();

    expect(stepTitle()).toBe('Your identity document');
    const error = page().querySelector('.choice-error')!;
    expect(error.textContent?.trim()).toBe('Document type is required');
    expect(
      page().querySelector('mat-button-toggle-group')?.getAttribute('aria-describedby'),
    ).toContain(error.id);
  });

  it('lists in the banner what the API says about fields the form does not have', async () => {
    await fillIn();

    await createAccount();
    backend.expectOne('/api/customers').flush(
      {
        title: 'Bad Request',
        status: 400,
        detail: 'Some fields are not valid',
        errors: { toString: 'Unknown field', middleName: 'Middle name is not allowed' },
      },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();

    expect(stepTitle()).toBe('Check your details');
    const banner = page().querySelector('[role="alert"]')?.textContent ?? '';
    expect(banner).toContain('Some fields are not valid');
    expect(banner).toContain('Unknown field');
    expect(banner).toContain('Middle name is not allowed');
  });

  it('forgets what the API said about a field once the visitor changes it', async () => {
    await fillIn();
    await createAccount();
    backend.expectOne('/api/customers').flush(
      {
        title: 'Bad Request',
        status: 400,
        detail: 'Some fields are not valid',
        errors: { documentNumber: 'Document number is not valid for a passport' },
      },
      { status: 400, statusText: 'Bad Request' },
    );
    await settle();

    await type('Document number', 'P7654321');

    expect(await (await field('Document number')).getTextErrors()).toEqual([]);
  });

  async function refuse(status: number, problem: object): Promise<void> {
    await fillIn();
    await createAccount();
    backend
      .expectOne('/api/customers')
      .flush(problem, { status, statusText: status === 409 ? 'Conflict' : 'Bad Request' });
    await settle();
  }

  it.each([
    [
      'document',
      'Document number',
      'Your identity document',
      'A customer with this document already exists',
    ],
    ['email', 'Email', 'How we reach you', 'A customer with this email already exists'],
  ])(
    'puts an already registered %s under its field, on its step, and moves the focus there',
    async (_what, label, step, detail) => {
      await refuse(409, { title: 'Conflict', status: 409, detail });

      expect(stepTitle()).toBe(step);
      expect(await (await field(label)).getTextErrors()).toEqual([detail]);
      const input = await (await (await field(label)).getControl())!.host();
      expect(await input.isFocused()).toBe(true);
      expect(page().querySelector('[role="alert"]')).toBeNull();
      expect(TestBed.inject(Router).url).toBe('/register');
    },
  );

  it('shows a refusal that names no field on top and moves the focus there', async () => {
    await refuse(400, {
      title: 'Bad Request',
      status: 400,
      detail: 'Customers must be at least 18 years old',
    });

    const alert = page().querySelector<HTMLElement>('[role="alert"]')!;
    expect(alert.textContent).toContain('Customers must be at least 18 years old');
    expect(document.activeElement).toBe(alert);
  });

  it('says the bank cannot be reached when the network is down', async () => {
    await fillIn();

    await createAccount();
    backend.expectOne('/api/customers').error(new ProgressEvent('error'));
    await settle();

    const alert = page().querySelector<HTMLElement>('[role="alert"]')!;
    expect(alert.textContent).toContain('IronVault cannot be reached right now');
    expect(document.activeElement).toBe(alert);
    expect(TestBed.inject(Router).url).toBe('/register');
  });

  it('takes the refusal away once the visitor changes a field', async () => {
    await refuse(400, {
      title: 'Bad Request',
      status: 400,
      detail: 'Customers must be at least 18 years old',
    });

    await edit('about you');
    await type('Date of birth', '1980-01-01');

    expect(page().querySelector('[role="alert"]')).toBeNull();
  });

  it('leads a customer who already has an account to the login page', () => {
    expect(page().querySelector('a[href="/login"]')?.textContent).toContain('Log in');
  });
});
