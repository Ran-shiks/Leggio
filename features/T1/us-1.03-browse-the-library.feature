@T1 @US-1.03
Feature: US-1.03 Browse, search, sort and filter the library
  As the admin
  I want to find a book quickly
  So that I spend my time reading and not looking for files

  Background:
    Given the library contains these books:
      | title               | author          | added      | last read  | status  |
      | Dracula             | Bram Stoker     | 2026-11-02 | 2026-12-10 | reading |
      | Emma                | Jane Austen     | 2026-11-20 |            | to read |
      | Il caffè di Sindona | Corrado Stajano | 2026-10-15 | 2026-11-30 | finished|
      | Frankenstein        | Mary Shelley    | 2026-12-01 | 2026-12-12 | reading |

  @ui @approved
  Scenario: The grid shows cover, title, author and progress
    When I open the library screen
    Then each book shows its cover, title and author
    And each book that has been opened shows a progress bar

  @ui @approved
  Scenario: An empty library explains what to do
    Given the library is empty
    When I open the library screen
    Then I see the message "Your library is empty. Import an EPUB or PDF to start."
    And I see the "Import" button

  @domain @approved
  Scenario Outline: Search by title or author ignores case and accents
    When I search for "<query>"
    Then the results are "<results>"

    Examples:
      | query   | results             |
      | drac    | Dracula             |
      | AUSTEN  | Emma                |
      | caffe   | Il caffè di Sindona |
      | shelley | Frankenstein        |

  @ui @approved
  Scenario: A search with no results says so
    When I search for "tolkien"
    Then I see the message "No books match \"tolkien\""

  @domain @approved
  Scenario Outline: Sort the library
    Sorting by author compares the author text as written, first name included.
    Dates sort newest first; books never read come last.

    When I sort by "<order>"
    Then the books are in this order: "<books>"

    Examples:
      | order      | books                                                |
      | last read  | Frankenstein, Dracula, Il caffè di Sindona, Emma     |
      | title      | Dracula, Emma, Frankenstein, Il caffè di Sindona     |
      | author     | Dracula, Il caffè di Sindona, Emma, Frankenstein     |
      | date added | Frankenstein, Emma, Dracula, Il caffè di Sindona     |

  @domain @approved
  Scenario Outline: Filter by reading status
    When I apply the filter "<filter>"
    Then the results are "<results>"

    Examples:
      | filter   | results               |
      | Reading  | Dracula, Frankenstein |
      | To read  | Emma                  |
      | Finished | Il caffè di Sindona   |

  @domain @approved
  Scenario: Search and filter work together
    When I apply the filter "Reading"
    And I search for "mary"
    Then the results are "Frankenstein"

  @ui @approved
  Scenario: The chosen sort order is remembered
    Given I sort by "title"
    When I close and reopen Leggio
    Then the library is sorted by "title"
