@T1 @US-1.17
Feature: US-1.17 Zoom the page with two fingers
  As the admin
  I want to make the page bigger or smaller with my fingers
  So that small text is never a problem on the phone

  @web @approved
  Scenario: Pinching out enlarges a PDF page
    Given the PDF "Thinking in Systems" is open in the reader on a touch screen
    When I pinch out
    Then the zoom is higher than before
    And the zoom is never above 400%

  @web @approved
  Scenario: Pinching in reduces a PDF page
    Given the PDF "Thinking in Systems" is open in the reader on a touch screen at 200% zoom
    When I pinch in
    Then the zoom is lower than before
    And the zoom is never below 50%

  @web @approved
  Scenario: Pinching out makes the text of an EPUB bigger
    Given "Dracula" is open in the reader on a touch screen
    When I pinch out
    Then the text size is larger than before
    And the reading position stays on the same passage

  @web @approved
  Scenario: Zoom buttons do the same as pinching
    Given the PDF "Thinking in Systems" is open in the reader on a touch screen
    When I tap the zoom in button
    Then the zoom is higher than before
    When I tap the zoom out button
    Then the zoom is back to the previous value

  @web @approved
  Scenario: Swiping still turns the page after zooming a PDF to fit
    Given the PDF "Thinking in Systems" is open in the reader on a touch screen
    When I swipe from right to left
    Then the next page is shown

  @web @approved
  Scenario: Bookmarks are one tap away in the annotations panel
    Given the current page of "Dracula" is bookmarked
    When I open the annotations panel on a touch screen
    Then the "Bookmarks" filter is visible
    When I choose the "Bookmarks" filter and tap the bookmark
    Then the reader goes to the bookmarked page
