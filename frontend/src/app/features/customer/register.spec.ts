import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatFormFieldHarness } from '@angular/material/form-field/testing';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatSelectHarness } from '@angular/material/select/testing';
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

  async function field(label: string): Promise<MatFormFieldHarness> {
    return loader.getHarness(MatFormFieldHarness.with({ floatingLabelText: label }));
  }

  async function type(label: string, value: string): Promise<void> {
    await ((await (await field(label)).getControl()) as MatInputHarness).setValue(value);
  }

  async function fillIn(changes: Record<string, string> = {}): Promise<void> {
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
    const documentType = (await (await field('Document type')).getControl()) as MatSelectHarness;
    await documentType.open();
    await documentType.clickOptions({ text: 'Passport' });
    for (const [label, value] of Object.entries(values)) {
      await type(label, value);
    }
  }

  async function createAccount(): Promise<void> {
    await (await loader.getHarness(MatButtonHarness.with({ text: 'Create account' }))).click();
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
    register.flush({ id: 7, firstName: 'Ana', closedAt: null }, { status: 201, statusText: 'Created' });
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

  it('refuses passwords that do not match before sending anything', async () => {
    await fillIn({ 'Repeat the password': 'CorrectHorse43!' });

    await createAccount();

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
  ])('checks the %s like the API before sending', async (label, value, message) => {
    await fillIn({ [label]: value });

    await createAccount();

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

    await createAccount();

    backend.expectNone('/api/customers');
    expect((await (await field(label)).getTextErrors())[0]).toBe(message);
  });

  it('refuses a password of only spaces, as the API does', async () => {
    await fillIn({ Password: '         ', 'Repeat the password': '         ' });

    await createAccount();

    backend.expectNone('/api/customers');
    expect(await (await field('Password')).getTextErrors()).toEqual(['Choose a password.']);
  });

  it('asks for every required field', async () => {
    await createAccount();

    backend.expectNone('/api/customers');
    expect(await (await field('First name')).getTextErrors()).toEqual(['Enter your first name.']);
    expect(await (await field('Second surname (optional)')).getTextErrors()).toEqual([]);
  });

  it('puts each field the API refuses under that field, with the detail on top', async () => {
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

    expect(page().querySelector('[role="alert"]')?.textContent).toContain(
      'Some fields are not valid',
    );
    expect(await (await field('Document number')).getTextErrors()).toEqual([
      'Document number is not valid for a passport',
    ]);
    expect(await (await field('Phone')).getTextErrors()).toEqual([
      'Phone number must be at most 50 characters',
    ]);
    expect(await (await field('First name')).getTextErrors()).toEqual([]);
  });

  it('shows what the API says about the document type under its select', async () => {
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

    expect(await (await field('Document type')).getTextErrors()).toEqual([
      'Document type is required',
    ]);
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
    ['document', 'Document number', 'A customer with this document already exists'],
    ['email', 'Email', 'A customer with this email already exists'],
  ])(
    'puts an already registered %s under its field and moves the focus there',
    async (_what, label, detail) => {
      await refuse(409, { title: 'Conflict', status: 409, detail });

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

    await type('Date of birth', '1980-01-01');

    expect(page().querySelector('[role="alert"]')).toBeNull();
  });

  it('leads a customer who already has an account to the login page', () => {
    expect(page().querySelector('a[href="/login"]')?.textContent).toContain('Log in');
  });
});
