interface PickerChangeEvent {
  detail: { value: string | number };
}

Component({
  properties: {
    options: { type: Array, value: [] as unknown[] },
    rangeKey: { type: String, value: '' },
    value: { type: Number, value: 0 },
    display: { type: String, value: '' },
  },
  methods: {
    onPickerChange(event: PickerChangeEvent) {
      this.triggerEvent('change', { value: event.detail.value });
    },
  },
});
