package io.proptastic.serials;

/**
 * A system of spreadsheet serial dates, a date and time as a number of days, for {@code
 * dates().inSerials(Serial.EXCEL_1900)} (decision 85).
 */
public enum Serial {
  /**
   * Excel's default: serial 1 is 1 January 1900, and serial 60 is 29 February 1900, a day that
   * never was, kept from Lotus 1-2-3; from 1 March 1900, serial 61, a serial is the days since 30
   * December 1899. Nothing before 1900.
   */
  EXCEL_1900,
  /**
   * Excel's other system, once the Mac's default: serial 0 is 1 January 1904, 1,462 below 1900's.
   */
  EXCEL_1904,
  /**
   * OLE Automation's, as .NET's {@code DateTime.ToOADate} writes it: the days since midnight, 30
   * December 1899, from 1 January 100; a negative value's fraction counts forward from its day, so
   * -1.25 is 06:00 on 29 December 1899.
   */
  OLE_AUTOMATION
}
