@T4 @US-4.02
Feature: US-4.02 Guests see only the shelves shared with them
  As the admin
  I want to choose, guest by guest, which shelves they can see
  So that my personal books stay private

  Background:
    Given the shelves "Novels" with "Emma" and "Private" with "Diary 2025" exist
    And the book "Dracula" is on no shelf
    And "Marco" is a guest connected from a browser

  @server @approved
  Scenario: A new guest sees nothing
    When "Marco" opens the library
    Then the library is empty
    And he sees "No books have been shared with you yet"

  @server @approved
  Scenario: Share a shelf with one guest
    When I share the shelf "Novels" with "Marco"
    Then "Marco" sees "Emma" in his library
    And "Marco" does not see "Diary 2025" or "Dracula"

  @server @approved
  Scenario: Sharing is per guest
    Given "Giulia" is another guest
    When I share the shelf "Novels" with "Marco" only
    Then "Giulia" does not see "Emma"

  @server @approved
  Scenario: A guest cannot open a book that is not shared, even by its address
    Given I shared only the shelf "Novels" with "Marco"
    When "Marco" asks the server for the book "Diary 2025" or its file
    Then the answer is "not found"

  @web @approved
  Scenario: Unsharing removes the shelf at once
    Given "Marco" has the library open with "Emma" visible
    When I stop sharing "Novels" with "Marco"
    Then "Emma" disappears from his library within 2 seconds

  @web @approved
  Scenario: Choose the shared shelves of a guest from the phone or the browser
    When I open the guest "Marco" in the browser as the admin
    Then I can tick the shelves "Novels" and "Private" to share them with him
