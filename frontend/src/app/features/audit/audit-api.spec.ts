import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ApplicationRef, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Paged, PageRequest } from '../../shared/paged';
import { AuditApi } from './audit-api';
import { AuditEntryResponse } from './models';

const ENTRY: AuditEntryResponse = {
  id: 9,
  transferId: 4,
  fromIban: 'ES8099990001450000000001',
  toIban: 'ES8899990001440000000003',
  amount: 25,
  currency: 'EUR',
  completedAt: '2026-12-07T10:00:00.120Z',
  recordedAt: '2026-12-07T10:00:00.180Z',
};

function pageOf(content: AuditEntryResponse[], number: number): Paged<AuditEntryResponse> {
  return { content, page: { size: 20, number, totalElements: 41, totalPages: 3 } };
}

describe('AuditApi', () => {
  let api: AuditApi;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    api = TestBed.inject(AuditApi);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('reads the page of the log it is asked for, and another when the page changes', async () => {
    const page = signal<PageRequest>({ page: 0, size: 20 });
    const entries = TestBed.runInInjectionContext(() => api.entries(page));
    TestBed.tick();

    const first = backend.expectOne((request) => request.url === '/api/audit-log');
    expect(first.request.method).toBe('GET');
    expect(first.request.params.get('page')).toBe('0');
    expect(first.request.params.get('size')).toBe('20');
    first.flush(pageOf([ENTRY], 0));
    await TestBed.inject(ApplicationRef).whenStable();
    expect(entries.value()).toEqual(pageOf([ENTRY], 0));

    page.set({ page: 2, size: 20 });
    TestBed.tick();
    const next = backend.expectOne((request) => request.url === '/api/audit-log');
    expect(next.request.params.get('page')).toBe('2');
    next.flush(pageOf([], 2));
  });
});
