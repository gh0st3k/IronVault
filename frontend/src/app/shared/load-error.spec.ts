import { HttpErrorResponse } from '@angular/common/http';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { TestBed } from '@angular/core/testing';
import { MatButtonHarness } from '@angular/material/button/testing';
import { LoadError } from './load-error';

describe('LoadError', () => {
  function render(error: unknown) {
    const fixture = TestBed.createComponent(LoadError);
    fixture.componentRef.setInput('error', error);
    return fixture;
  }

  it('shows the detail of the problem as an alert', async () => {
    const fixture = render(
      new HttpErrorResponse({ status: 403, error: { title: 'Forbidden', detail: 'Not yours' } }),
    );
    await fixture.whenStable();

    const alert: HTMLElement = fixture.nativeElement.querySelector('[role="alert"]');
    expect(alert.textContent).toContain('Not yours');
  });

  it('asks to load again when the user presses Try again', async () => {
    const fixture = render(new HttpErrorResponse({ status: 0 }));
    const retries = vi.fn();
    fixture.componentInstance.retry.subscribe(retries);

    const button = await TestbedHarnessEnvironment.loader(fixture).getHarness(
      MatButtonHarness.with({ text: 'Try again' }),
    );
    await button.click();

    expect(retries).toHaveBeenCalledTimes(1);
  });
});
