// A page of a list, as the API writes Spring Data's PagedModel: the items under content and the totals
// under page. number counts from 0, like the page query parameter
export interface Paged<T> {
  readonly content: readonly T[];
  readonly page: {
    readonly size: number;
    readonly number: number;
    readonly totalElements: number;
    readonly totalPages: number;
  };
}

// What a list asks for: the page (from 0) and how many rows it holds
export interface PageRequest {
  readonly page: number;
  readonly size: number;
}
