import { clearTranslations, loadTranslations } from '@angular/localize';
import { paginatorLabels } from './paginator-labels';

describe('paginatorLabels', () => {
  afterEach(() => clearTranslations());

  it('counts the rows of a page as Material does', () => {
    const labels = paginatorLabels();

    expect(labels.getRangeLabel(0, 10, 25)).toBe('1 – 10 of 25');
    expect(labels.getRangeLabel(2, 10, 25)).toBe('21 – 25 of 25');
    expect(labels.getRangeLabel(0, 10, 0)).toBe('0 of 0');
    expect(labels.nextPageLabel).toBe('Next page');
  });

  it('uses the words of the language the app runs in', () => {
    loadTranslations({
      'paginator.next': 'Páxina seguinte',
      'paginator.range': '{$first} – {$last} de {$length}',
    });
    const labels = paginatorLabels();

    expect(labels.nextPageLabel).toBe('Páxina seguinte');
    expect(labels.getRangeLabel(1, 10, 25)).toBe('11 – 20 de 25');
  });
});
