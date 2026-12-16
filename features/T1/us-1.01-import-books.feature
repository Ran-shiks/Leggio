@T1 @US-1.01
Feature: US-1.01 Import books into the library
  As the admin
  I want to import EPUB and PDF files into Leggio
  So that I can read all my books from a single library

  Imported files are copied into the app's private storage.
  A file whose SHA-256 fingerprint is already in the library is a duplicate.

  Background:
    Given the library is empty

  @domain @approved
  Scenario: Import a single EPUB file
    Given a valid EPUB file "dracula.epub"
    When I import "dracula.epub"
    Then the library contains 1 book
    And the book file is stored in the app's private storage
    And the book source is "import"

  @domain @approved
  Scenario: Import several files at once
    Given the valid files "dracula.epub", "frankenstein.pdf" and "emma.epub"
    When I import the files together
    Then the library contains 3 books

  @domain @approved
  Scenario: A duplicate file is skipped
    Given the library contains a book imported from "dracula.epub"
    When I import a file named "dracula-copy.epub" with exactly the same content
    Then the library contains 1 book
    And I see the message "Already in your library: Dracula"

  @domain @approved
  Scenario: Same file name with different content is not a duplicate
    Given the library contains a book imported from "notes.pdf"
    When I import a different file that is also named "notes.pdf"
    Then the library contains 2 books

  @domain @approved
  Scenario Outline: Unsupported formats are rejected
    When I import "<file>"
    Then the library is empty
    And I see the message "Unsupported format: <file>. Leggio reads EPUB and PDF."

    Examples:
      | file       |
      | story.mobi |
      | comic.cbz  |
      | notes.txt  |

  @domain @approved
  Scenario: A damaged file is rejected
    Given a file "broken.epub" that is not a valid EPUB
    When I import "broken.epub"
    Then the library is empty
    And I see the message "Cannot open broken.epub: the file is damaged"

  @domain @approved
  Scenario: Importing a mix reports each skipped file
    Given the files "dracula.epub", "dracula-copy.epub" and "story.mobi"
    And "dracula-copy.epub" has exactly the same content as "dracula.epub"
    When I import the files together
    Then the library contains 1 book
    And I see the summary "1 book imported, 2 skipped"
    And the summary lists "dracula-copy.epub" as "already in your library"
    And the summary lists "story.mobi" as "unsupported format"

  @ui @approved
  Scenario: Import from the system file picker
    Given I am on the library screen
    When I tap "Import"
    And I choose "dracula.epub" and "frankenstein.pdf" in the system file picker
    Then the library grid shows "Dracula" and "Frankenstein"

  @ui @approved
  Scenario: Import from another app with "Open with" or "Share"
    Given another app shares the file "dracula.epub" with Leggio
    When Leggio opens
    Then "Dracula" is added to the library
    And the library screen is shown with "Dracula" highlighted
