import { HarnessLoader } from '@angular/cdk/testing';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { MATERIAL_ANIMATIONS } from '@angular/material/core';
import { MatInputHarness } from '@angular/material/input/testing';
import { MatSnackBarHarness } from '@angular/material/snack-bar/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { logInAs } from '../../../testing/log-in';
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

    it('disables the button while the request runs', async () => {
      await (await field('phone')).setValue('+34 611 111 111');

      await save();

      const button = await loader.getHarness(MatButtonHarness.with({ text: 'Save changes' }));
      expect(await button.isDisabled()).toBe(true);
      backend.expectOne('/api/customers/42').flush(null, NO_CONTENT);
      await answer({ ...DETAIL, phone: '+34 611 111 111' });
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
});
