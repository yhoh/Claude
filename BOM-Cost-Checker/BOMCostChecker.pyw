"""BOM Cost Checker 실행 파일. 윈도우에서 더블클릭하면 콘솔 창 없이 화면이 열린다."""

import sys
from pathlib import Path

# 어느 폴더에서 실행하든 bomcost 패키지를 찾을 수 있게 한다
sys.path.insert(0, str(Path(__file__).resolve().parent))

from bomcost.gui import main  # noqa: E402

if __name__ == "__main__":
    sys.exit(main())
