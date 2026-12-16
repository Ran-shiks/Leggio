@T2 @US-2.04
Feature: US-2.04 Bookmarks
  As the admin
  I want to bookmark a place in a book
  So that I can go back to it later

  @web @approved
  Scenario: Bookmark the current page
    Given I am reading the EPUB "Dracula" at 42%
    When I tap the bookmark button
    Then the bookmark button shows the page as bookmarked
    And the host has saved a bookmark at 42%

  @web @approved
  Scenario: Remove a bookmark
    Given the current page of "Dracula" is bookmarked
    When I tap the bookmark button
    Then the bookmark button shows the page as not bookmarked

  @web @approved
  Scenario: Jump to a bookmark
    Given "Thinking in Systems" has a bookmark at page 87
    And I am reading "Thinking in Systems" at page 3
    When I open the bookmark at page 87 from the annotations panel
    Then the progress reads "Page 87 of 240"
