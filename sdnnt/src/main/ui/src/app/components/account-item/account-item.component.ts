import { Component, Input, ChangeDetectionStrategy } from '@angular/core';

@Component({
    selector: 'app-account-item',
    templateUrl: './account-item.component.html',
    changeDetection: ChangeDetectionStrategy.Eager,
    styleUrls: ['./account-item.component.scss']
})
export class AccountItemComponent {

  @Input() item;
  constructor() { }


}
