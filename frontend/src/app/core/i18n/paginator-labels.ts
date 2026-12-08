import { MatPaginatorIntl } from '@angular/material/paginator';

// Material writes the words of its paginators in English; app.config.ts provides these in their place.
// Built when the first paginator asks for them, once the translations are loaded
export function paginatorLabels(): MatPaginatorIntl {
  const labels = new MatPaginatorIntl();
  labels.itemsPerPageLabel = $localize`:@@paginator.perPage:Items per page:`;
  labels.nextPageLabel = $localize`:@@paginator.next:Next page`;
  labels.previousPageLabel = $localize`:@@paginator.previous:Previous page`;
  labels.firstPageLabel = $localize`:@@paginator.first:First page`;
  labels.lastPageLabel = $localize`:@@paginator.last:Last page`;
  // Material's own count, "11 – 20 of 25", with "of" in the language of the app
  labels.getRangeLabel = (page, pageSize, length) => {
    if (length === 0 || pageSize === 0) {
      return $localize`:@@paginator.none:0 of ${length}:length:`;
    }
    const start = page * pageSize;
    const end = start < length ? Math.min(start + pageSize, length) : start + pageSize;
    return $localize`:@@paginator.range:${start + 1}:first: – ${end}:last: of ${length}:length:`;
  };
  return labels;
}
