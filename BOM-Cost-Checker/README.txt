BOM Cost Checker 설치와 사용 안내
=================================

1. Python 설치 (처음 한 번)
   - https://www.python.org/downloads/windows/ 에서 "Latest Python 3 Release"의
     "Windows installer (64-bit)"를 내려받아 실행합니다.
   - 첫 화면 아래의 "Add python.exe to PATH"를 반드시 체크하고 [Install Now]를 누릅니다.

2. 프로그램 준비 (처음 한 번)
   - 이 BOM-Cost-Checker 폴더를 내 PC의 원하는 곳(예: D:\BOM-Cost-Checker)에 둡니다.
   - install.bat 을 더블클릭합니다. 필요한 패키지를 설치하고 바탕화면에 바로가기를 만듭니다.
   - 폴더를 다른 곳으로 옮기면 install.bat 을 한 번 더 실행합니다.

3. 내 단가 DB 만들기
   - 바탕화면의 "BOM Cost Checker"를 실행합니다.
   - [찾아보기…]로 내 PC의 자재일보 폴더와 물품구매품의서 폴더를 고릅니다.
   - [DB 갱신]을 누릅니다. 처음에는 몇 분 걸립니다.
   - 단가 DB 파일은 따로 고르지 않으면 %LOCALAPPDATA%\BOMCostChecker\단가DB.db 에 만들어집니다.
   - 새 자재일보나 품의서를 받으면 폴더에 넣고 [DB 갱신]을 다시 누릅니다.
   - 달러 등 외화 단가를 원화로 바꾸려면 DB 갱신할 때 인터넷이 되어야 합니다.

4. 부품 조회
   - 부품번호를 넣고 Enter. 왼쪽은 자재일보, 오른쪽은 물품구매품의서 결과입니다.
   - 줄을 더블 클릭하면 원본 엑셀 파일이 열립니다.

새 버전을 받으면 이 폴더의 bomcost 폴더와 BOMCostChecker.pyw 를 바꾸면 됩니다.
내 단가 DB와 설정은 그대로 남습니다.
