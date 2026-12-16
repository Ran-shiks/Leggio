@T2 @US-2.01
Feature: US-2.01 Highlight text in five colours
  As the admin
  I want to highlight passages in different colours
  So that I can find the important parts of a book again

  Background:
    Given I am reading the EPUB "Dracula"

  @web @approved
  Scenario: Highlight a selection
    When I select the text "The castle is a veritable prison"
    And I choose colour 2
    Then the text "The castle is a veritable prison" is highlighted with colour 2
    And the host has saved a highlight with colour 2 and the quote "The castle is a veritable prison"

  @web @approved
  Scenario: The saved highlight follows the locator contract
    When I highlight the text "The castle is a veritable prison" with colour 1
    Then the saved locator has "kind" equal to "range"
    And the saved locator has an "epub.cfi" value
    And the saved locator has a "quote.exact" equal to "The castle is a veritable prison"

  @web @approved
  Scenario: Change the colour of a highlight
    Given the text "The castle is a veritable prison" is highlighted with colour 2
    When I tap the highlight and choose colour 4
    Then the text "The castle is a veritable prison" is highlighted with colour 4

  @web @approved
  Scenario: Delete a highlight
    Given the text "The castle is a veritable prison" is highlighted with colour 2
    When I tap the highlight and choose "Delete"
    Then the text "The castle is a veritable prison" is not highlighted
    And the host has marked the highlight as deleted

  @web @approved
  Scenario: Highlights are still there after reopening the book
    Given the text "The castle is a veritable prison" is highlighted with colour 3
    When I close the book and open it again at the same page
    Then the text "The castle is a veritable prison" is highlighted with colour 3

  @web @approved
  Scenario: Highlight text in a PDF
    Given I am reading the PDF "Thinking in Systems" at page 12
    When I highlight the text "A system is more than the sum of its parts" with colour 1
    Then the text "A system is more than the sum of its parts" is highlighted with colour 1
    And the saved locator has a "pdf.page" equal to 12

  @web @approved
  Scenario: A PDF without text explains why highlights are not available
    Given I am reading the PDF "scanned.pdf" that contains only scanned images
    When I try to select text
    Then I see the message "This PDF contains only images: highlights and notes are not available"
