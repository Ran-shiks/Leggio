@T1 @US-1.08
Feature: US-1.08 Read EPUB and PDF books in the app
  As the admin
  I want to open a book and turn its pages
  So that I can read on my phone

  The reader is the shared web reader inside a WebView.
  Before the server exists (T1, T2), @web scenarios run against an in-memory TestHost.

  @web @approved
  Scenario: A new EPUB opens at the beginning
    Given the EPUB "Dracula" has never been opened
    When I open "Dracula"
    Then the reader shows the start of the first chapter
    And the progress reads "0% · Chapter 1"

  @web @approved
  Scenario: A new PDF opens at page 1
    Given the PDF "Thinking in Systems" with 240 pages has never been opened
    When I open "Thinking in Systems"
    Then the reader shows page 1
    And the progress reads "Page 1 of 240"

  @web @approved
  Scenario: Turn pages forwards and backwards
    Given I am reading the PDF "Thinking in Systems" at page 10
    When I go to the next page
    Then the progress reads "Page 11 of 240"
    When I go to the previous page
    Then the progress reads "Page 10 of 240"

  @web @approved
  Scenario: EPUB progress shows percentage and chapter
    Given I am reading the EPUB "Dracula"
    When I move to a point 42% through the book, in chapter 7
    Then the progress reads "42% · Chapter 7"

  @ui @approved
  Scenario: Tap and swipe turn the page
    Given I am reading "Dracula" in the app
    When I tap the right edge of the screen
    Then the reader shows the next page
    When I swipe from left to right
    Then the reader shows the previous page

  @web @approved
  Scenario: A large PDF opens without loading the whole file
    Given a PDF of 250 MB with 900 pages
    When I open it
    Then page 1 is shown within 3 seconds
    And the reader has requested less than 10% of the file

  @web @approved
  Scenario: A PDF without text opens normally
    Given the PDF "scanned.pdf" contains only scanned images
    When I open "scanned.pdf"
    Then the reader shows page 1

  @ui @approved
  Scenario: Back returns to the library
    Given I am reading "Dracula" in the app
    When I press Back
    Then I see the library screen
