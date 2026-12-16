@T2 @US-2.08
Feature: US-2.08 Search inside a book
  As the admin
  I want to search for words in the book I am reading
  So that I can find a passage I remember

  @web @approved
  Scenario: Results show each match in context
    Given I am reading the EPUB "Dracula"
    When I search the book for "veritable prison"
    Then I see 1 result with the surrounding words and its chapter

  @web @approved
  Scenario: Search ignores case
    Given I am reading the EPUB "Dracula"
    When I search the book for "VERITABLE"
    Then I see at least 1 result

  @web @approved
  Scenario: Jump to a result
    Given I am reading the EPUB "Dracula"
    And I searched the book for "veritable prison"
    When I tap the first result
    Then the text "veritable prison" is on the page shown and marked

  @web @approved
  Scenario: Search in a PDF
    Given I am reading the PDF "Thinking in Systems"
    When I search the book for "feedback loop"
    Then each result shows its page number

  @web @approved
  Scenario: No results
    Given I am reading the EPUB "Dracula"
    When I search the book for "spaceship"
    Then I see the message "No results for \"spaceship\""

  @web @approved
  Scenario: A PDF without text cannot be searched
    Given I am reading the PDF "scanned.pdf" that contains only scanned images
    When I open the search
    Then I see the message "This PDF contains only images: search is not available"
