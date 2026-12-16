@T1 @US-1.09
Feature: US-1.09 Resume reading where I left off
  As the admin
  I want every book to reopen exactly where I stopped
  So that I never have to look for my place

  @web @approved
  Scenario: An EPUB reopens at the same passage
    Given I am reading "Dracula" with the sentence "The castle is a veritable prison" at the top of the page
    When I close the book and open it again
    Then the sentence "The castle is a veritable prison" is on the page shown

  @web @approved
  Scenario: A PDF reopens at the same page
    Given I am reading "Thinking in Systems" at page 87
    When I close the book and open it again
    Then the progress reads "Page 87 of 240"

  @web @approved
  Scenario: The position is saved at every page turn
    Given I am reading "Dracula"
    When I go to the next page
    Then the host has received a saved position within 1 second

  @web @approved
  Scenario: The saved position follows the locator contract
    Given I am reading the EPUB "Dracula"
    When I go to the next page
    Then the saved locator has "v" equal to 1 and "kind" equal to "position"
    And the saved locator has an "epub.cfi" value and no "pdf" value
    And the saved locator has a "progression" between 0 and 1

  @ui @approved
  Scenario: The position survives the app being closed by the system
    Given I am reading "Dracula" at 35%
    When Android closes Leggio in the background
    And I open "Dracula" again
    Then the progress reads between 34% and 36%

  @domain @approved
  Scenario: Reading updates the library
    Given "Dracula" was last read on 2026-12-01
    And "Emma" was last read on 2026-12-10
    When I read "Dracula" on 2026-12-14 up to 60%
    Then the progress bar of "Dracula" in the library shows 60%
    And "Dracula" comes first when sorting by "last read"
