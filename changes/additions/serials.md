- **Spreadsheet serial dates: `dates().inSerials(Serial.EXCEL_1900)`.** The `serials` module, in
  the core jar as `io.proptastic.serials`, draws dates or date-times as serial numbers in Excel's
  1900 system, its 1904 system or OLE Automation's, so business days, grids and calendar edges
  carry over, and a counterexample shrinks to the anchor's serial, 36892.0. It adds the serials no
  real date gives where the range reaches them, Excel 1900's 0 and fictitious 60 first, and OLE
  Automation's negative values, whose fraction counts forward. The contract pins golden serials,
  checked against Microsoft's documentation (decision 85).
