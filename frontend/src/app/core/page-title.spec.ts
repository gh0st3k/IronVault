import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Title } from '@angular/platform-browser';
import { provideRouter, TitleStrategy } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { PageTitle } from './page-title';

@Component({ template: '' })
class Blank {}

describe('PageTitle', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'cards', title: 'Cards', component: Blank },
          { path: 'untitled', component: Blank },
        ]),
        { provide: TitleStrategy, useClass: PageTitle },
      ],
    });
  });

  it('puts the page title before the brand in the browser tab', async () => {
    await RouterTestingHarness.create('/cards');

    expect(TestBed.inject(Title).getTitle()).toBe('Cards | IronVault');
  });

  it('shows only the brand for a page without a title', async () => {
    await RouterTestingHarness.create('/untitled');

    expect(TestBed.inject(Title).getTitle()).toBe('IronVault');
  });
});
