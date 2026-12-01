import { Component, Input, ChangeDetectionStrategy } from '@angular/core';
import { SolrDocument } from 'src/app/shared/solr-document';

@Component({
    selector: 'app-result-actions-search',
    templateUrl: './result-actions-search.component.html',
    changeDetection: ChangeDetectionStrategy.Eager,
    styleUrls: ['./result-actions-search.component.scss']
})
export class ResultActionsSearchComponent {

  @Input() doc: SolrDocument;

  hasNavhr: boolean;
  view: string;


  constructor() { }


}
